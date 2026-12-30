package com.agricontract.inspection;

import com.agricontract.eventing.EventEnvelope;
import com.agricontract.eventing.EventEnvelopeCodec;
import com.agricontract.inspection.infrastructure.config.AssignmentRabbitConfiguration;
import com.agricontract.inspection.infrastructure.config.Level2FileRabbitConfiguration;
import com.agricontract.inspection.infrastructure.persistence.JdbcDeadLetterStore;
import com.rabbitmq.client.impl.ValueReader;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.containers.RabbitMQContainer;
import static org.assertj.core.api.Assertions.*;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@SpringBootTest(properties = {"SERVICE_INTERNAL_SECRET=test-service-secret", "GATEWAY_INTERNAL_SECRET=test-gateway-secret",
        "VIETNAM_HOLIDAYS=2026-01-01", "inspection.assignment.scheduler-enabled=false",
        "inspection.dlq-monitor.enabled=false", "agricontract.eventing.outbox.enabled=false"})
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class DeadLetterIngestionMySqlRabbitTest {
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0.42")
            .withDatabaseName("inspection_db").withUsername("inspection_migration")
            .withPassword("test-migration-password").withEnv("MYSQL_ROOT_HOST", "%")
            .withUrlParam("connectionTimeZone", "UTC").withUrlParam("forceConnectionTimeZoneToSession", "true");
    static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:3.13-alpine");
    static final JdbcTemplate ADMIN;
    static {
        MYSQL.start(); RABBIT.start();
        Flyway.configure().dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword())
                .locations("classpath:db/migration").load().migrate();
        ADMIN = new JdbcTemplate(new DriverManagerDataSource(MYSQL.getJdbcUrl(), "root", MYSQL.getPassword()));
        ADMIN.execute("CREATE USER 'inspection_runtime'@'%' IDENTIFIED BY 'test-runtime-password'");
        for (String table : ADMIN.queryForList("SELECT table_name FROM information_schema.tables WHERE table_schema='inspection_db' "
                + "AND table_name NOT IN ('dead_letter','dead_letter_action')", String.class)) {
            ADMIN.execute("GRANT SELECT, INSERT, UPDATE, DELETE ON inspection_db.`" + table + "` TO 'inspection_runtime'@'%'");
        }
        try {
            String sql = Files.readString(Path.of("ops/dead-letter-grants.sql")).replaceAll("(?m)--[^\\r\\n]*", "");
            for (String statement : sql.split(";")) if (!statement.isBlank()) ADMIN.execute(statement);
        } catch (Exception failure) { throw new ExceptionInInitializerError(failure); }
    }
    @DynamicPropertySource static void properties(DynamicPropertyRegistry p) {
        p.add("spring.datasource.url", MYSQL::getJdbcUrl);
        p.add("spring.datasource.username", () -> "inspection_runtime");
        p.add("spring.datasource.password", () -> "test-runtime-password");
        p.add("spring.flyway.user", MYSQL::getUsername); p.add("spring.flyway.password", MYSQL::getPassword);
        p.add("spring.rabbitmq.host", RABBIT::getHost); p.add("spring.rabbitmq.port", RABBIT::getAmqpPort);
        p.add("spring.rabbitmq.username", RABBIT::getAdminUsername); p.add("spring.rabbitmq.password", RABBIT::getAdminPassword);
    }
    @Autowired JdbcTemplate db;
    @Autowired RabbitTemplate rabbit;
    @Autowired EventEnvelopeCodec codec;
    @SpyBean(proxyTargetAware = true) JdbcDeadLetterStore store;
    @BeforeEach void clean() {
        reset(store);
        ADMIN.update("DELETE FROM dead_letter_action");
        ADMIN.update("DELETE FROM dead_letter");
    }

    @Test void allOwnedQueuesPersistIdentityOriginalBytesAndTypedHeaders() throws Exception {
        for (String queue : java.util.List.of(AssignmentRabbitConfiguration.QUEUE, AssignmentRabbitConfiguration.STAFF_QUEUE,
                Level2FileRabbitConfiguration.READY_QUEUE, Level2FileRabbitConfiguration.NOTICE_QUEUE)) {
            EventEnvelope event = event();
            Message message = message(event);
            message.getMessageProperties().setHeader("x-original-routing-key", "inspection.original_event");
            message.getMessageProperties().setHeader("opaque", com.rabbitmq.client.impl.LongStringHelper.asLongString(new byte[]{-1, 0, 1}));
            rabbit.send(AssignmentRabbitConfiguration.DLX, queue, message);
            await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> assertThat(db.queryForObject(
                    "SELECT COUNT(*) FROM dead_letter WHERE queue=? AND event_id=?", Integer.class, queue, event.eventId().toString())).isEqualTo(1));
            var row = db.queryForMap("SELECT * FROM dead_letter WHERE queue=? AND event_id=?", queue, event.eventId().toString());
            assertThat(row.get("original_routing_key")).isEqualTo("inspection.original_event");
            assertThat((byte[]) row.get("body")).isEqualTo(message.getBody());
            var headers = new ValueReader(new DataInputStream(new ByteArrayInputStream((byte[]) row.get("headers")))).readTable();
            assertThat(((com.rabbitmq.client.LongString) headers.get("opaque")).getBytes()).containsExactly(-1, 0, 1);
        }
    }

    @Test void duplicatesAreSkippedAndFailedReplayReopensExistingRow() {
        EventEnvelope event = event(); Message message = message(event);
        send(message);
        awaitCount(1);
        send(message);
        await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> verify(store, atLeast(2)).ingest(anyString(), anyString(), any(), any(), any()));
        assertThat(db.queryForObject("SELECT failure_count FROM dead_letter WHERE event_id=?", Integer.class, event.eventId().toString())).isEqualTo(1);
        db.update("UPDATE dead_letter SET status='REPLAYED' WHERE event_id=?", event.eventId().toString());
        send(message);
        await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> assertThat(db.queryForObject(
                "SELECT failure_count FROM dead_letter WHERE event_id=?", Integer.class, event.eventId().toString())).isEqualTo(2));
        assertThat(db.queryForObject("SELECT status FROM dead_letter WHERE event_id=?", String.class, event.eventId().toString())).isEqualTo("OPEN");
        assertThat(db.queryForObject("SELECT COUNT(*) FROM dead_letter_action WHERE event_id=? AND action_type='FAILED_AGAIN'", Integer.class, event.eventId().toString())).isEqualTo(1);
    }

    @Test void malformedEnvelopesAreRetained() {
        byte[] body = {0, 1, -1};
        send(new Message(body, new MessageProperties()));
        awaitCount(1);
        var row = db.queryForMap("SELECT body, event_id, status FROM dead_letter");
        assertThat((byte[]) row.get("body")).isEqualTo(body);
        assertThat(row.get("event_id")).isNull();
        assertThat(row.get("status")).isEqualTo("OPEN");
    }

    @Test void rejectedConsumerDeliveryIsPersistedWithBrokerDeathHeaders() throws Exception {
        byte[] body = "{}".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        rabbit.send("agricontract.contracts", AssignmentRabbitConfiguration.KEY, new Message(body, new MessageProperties()));
        awaitCount(1);
        var row = db.queryForMap("SELECT queue, original_routing_key, body, headers, event_id FROM dead_letter");
        assertThat(row.get("queue")).isEqualTo(AssignmentRabbitConfiguration.QUEUE);
        assertThat(row.get("original_routing_key")).isEqualTo(AssignmentRabbitConfiguration.KEY);
        assertThat((byte[]) row.get("body")).isEqualTo(body);
        assertThat(row.get("event_id")).isNull();
        var headers = new ValueReader(new DataInputStream(new ByteArrayInputStream((byte[]) row.get("headers")))).readTable();
        assertThat(headers).containsKey("x-death");
    }

    @Test void deduplicationIsScopedToTheConsumerQueue() {
        EventEnvelope event = event(); Message message = message(event);
        send(message);
        rabbit.send(AssignmentRabbitConfiguration.DLX, AssignmentRabbitConfiguration.STAFF_QUEUE, message);
        awaitCount(2);
        assertThat(db.queryForList("SELECT queue FROM dead_letter WHERE event_id=?", String.class, event.eventId().toString()))
                .containsExactlyInAnyOrder(AssignmentRabbitConfiguration.QUEUE, AssignmentRabbitConfiguration.STAFF_QUEUE);
    }

    @Test void persistenceFailureIsRedeliveredBeforeAck() {
        doThrow(new org.springframework.dao.DataAccessResourceFailureException("test failure"))
                .when(store).ingest(anyString(), anyString(), any(), any(), any());
        EventEnvelope event = event(); send(message(event));
        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> verify(store, atLeast(4)).ingest(anyString(), anyString(), any(), any(), any()));
        assertThat(db.queryForObject("SELECT COUNT(*) FROM dead_letter", Integer.class)).isZero();
        reset(store);
        awaitCount(1);
        assertThat(db.queryForObject("SELECT event_id FROM dead_letter", String.class)).isEqualTo(event.eventId().toString());
    }

    @Test void actionFailureRollsBackReopeningAndRuntimeHistoryIsAppendOnly() {
        EventEnvelope event = event(); Message message = message(event);
        send(message); awaitCount(1);
        db.update("UPDATE dead_letter SET status='REPLAYED' WHERE event_id=?", event.eventId().toString());
        ADMIN.execute("REVOKE INSERT ON inspection_db.dead_letter_action FROM 'inspection_runtime'@'%'");
        try {
            assertThatThrownBy(() -> store.ingest(AssignmentRabbitConfiguration.QUEUE, AssignmentRabbitConfiguration.KEY,
                    message.getBody(), new byte[0], event)).isInstanceOf(org.springframework.dao.DataAccessException.class);
            var row = db.queryForMap("SELECT status, failure_count FROM dead_letter WHERE event_id=?", event.eventId().toString());
            assertThat(row.get("status")).isEqualTo("REPLAYED");
            assertThat(((Number) row.get("failure_count")).intValue()).isEqualTo(1);
        } finally { ADMIN.execute("GRANT INSERT ON inspection_db.dead_letter_action TO 'inspection_runtime'@'%'"); }
        assertThatThrownBy(() -> db.update("UPDATE dead_letter_action SET reason='changed'"))
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThatThrownBy(() -> db.update("DELETE FROM dead_letter_action"))
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
    }

    private EventEnvelope event() {
        return new EventEnvelope(UUID.randomUUID(), "inspection.test_event", 1, Instant.now(), "test-service",
                UUID.randomUUID().toString(), "test-correlation", null, null, Map.of());
    }
    private Message message(EventEnvelope event) {
        return new Message(codec.toJson(event).getBytes(java.nio.charset.StandardCharsets.UTF_8), new MessageProperties());
    }
    private void send(Message message) { rabbit.send(AssignmentRabbitConfiguration.DLX, AssignmentRabbitConfiguration.KEY, message); }
    private void awaitCount(int count) {
        await().atMost(Duration.ofSeconds(20)).untilAsserted(() ->
                assertThat(db.queryForObject("SELECT COUNT(*) FROM dead_letter", Integer.class)).isEqualTo(count));
    }
}
