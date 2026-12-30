package com.agricontract.reputation.infrastructure;

import com.agricontract.reputation.infrastructure.messaging.ReputationFactConsumerTest;
import com.agricontract.reputation.infrastructure.persistence.JdbcDeadLetterStore;
import com.rabbitmq.client.impl.ValueReader;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@SpringBootTest(properties = {"reputation.dlq-monitor.enabled=false", "gateway.internal-secret=ingestion-test-secret"})
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class DeadLetterIngestionMySqlRabbitTest {
    private static final String QUEUE = "reputation-svc.contract.settled";
    private static final GenericContainer<?> BROKER = new GenericContainer<>("rabbitmq:3.13-management")
            .withExposedPorts(5672)
            .waitingFor(org.testcontainers.containers.wait.strategy.Wait.forLogMessage(".*Server startup complete.*\\n", 1));
    static { BROKER.start(); }

    @DynamicPropertySource static void properties(DynamicPropertyRegistry registry) {
        ReputationDatabaseFixture.properties(registry);
        registry.add("spring.rabbitmq.host", BROKER::getHost);
        registry.add("spring.rabbitmq.port", () -> BROKER.getMappedPort(5672));
        registry.add("spring.rabbitmq.username", () -> "guest");
        registry.add("spring.rabbitmq.password", () -> "guest");
    }

    @Autowired RabbitTemplate rabbit;
    @Autowired JdbcTemplate db;
    @Autowired com.agricontract.eventing.EventEnvelopeCodec codec;
    @SpyBean(proxyTargetAware = true) JdbcDeadLetterStore store;

    @BeforeEach void clean() {
        reset(store);
        ReputationDatabaseFixture.ADMIN.update("DELETE FROM dead_letter_action");
        ReputationDatabaseFixture.ADMIN.update("DELETE FROM dead_letter");
    }

    @Test void persistsRawDeliveryAndDeduplicatesThenReopensFailedReplay() throws Exception {
        var event = ReputationFactConsumerTest.event("contract.settled");
        event.put("correlationId", "c".repeat(300));
        String eventId = event.path("eventId").asText();
        Message original = ReputationFactConsumerTest.message(event);
        original.getMessageProperties().setHeader("binary", new byte[] {0, -1, 42});
        original.getMessageProperties().setHeader("opaque", com.rabbitmq.client.impl.LongStringHelper.asLongString(new byte[] {-1, 0, 1}));
        original.getMessageProperties().setHeader("x-original-routing-key", "contract.settled");
        send(original);
        awaitCount(1);
        var row = db.queryForMap("SELECT * FROM dead_letter WHERE event_id=?", eventId);
        assertThat((byte[]) row.get("body")).isEqualTo(original.getBody());
        assertThat(row.get("queue")).isEqualTo(QUEUE);
        assertThat(row.get("original_routing_key")).isEqualTo("contract.settled");
        assertThat(row.get("correlation_id")).isEqualTo("c".repeat(300));
        var headers = new ValueReader(new DataInputStream(new ByteArrayInputStream((byte[]) row.get("headers")))).readTable();
        assertThat((byte[]) headers.get("binary")).containsExactly(0, -1, 42);
        assertThat(((com.rabbitmq.client.LongString) headers.get("opaque")).getBytes()).containsExactly(-1, 0, 1);
        send(original);
        await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> verify(store, atLeast(2)).ingest(anyString(), anyString(), any(), any(), any()));
        assertThat(db.queryForObject("SELECT failure_count FROM dead_letter WHERE event_id=?", Integer.class, eventId)).isEqualTo(1);
        db.update("UPDATE dead_letter SET status='REPLAYED' WHERE event_id=?", eventId);
        send(original);
        await().atMost(Duration.ofSeconds(15)).untilAsserted(() -> assertThat(db.queryForObject(
                "SELECT failure_count FROM dead_letter WHERE event_id=?", Integer.class, eventId)).isEqualTo(2));
        assertThat(db.queryForObject("SELECT status FROM dead_letter WHERE event_id=?", String.class, eventId)).isEqualTo("OPEN");
        assertThat(db.queryForObject("SELECT last_reason FROM dead_letter WHERE event_id=?", String.class, eventId)).isEqualTo("Replay failed again");
        assertThat(db.queryForObject("SELECT COUNT(*) FROM dead_letter_action WHERE event_id=? AND action_type='FAILED_AGAIN'", Integer.class, eventId)).isEqualTo(1);
    }

    @Test void storesMalformedBytesWithoutAnEventId() {
        byte[] body = new byte[] {0, 1, -1};
        send(new Message(body, new MessageProperties()));
        awaitCount(1);
        var row = db.queryForMap("SELECT body, event_id, status FROM dead_letter");
        assertThat((byte[]) row.get("body")).isEqualTo(body);
        assertThat(row.get("event_id")).isNull();
        assertThat(row.get("status")).isEqualTo("OPEN");
    }

    @Test void databaseFailureDoesNotAcknowledgeDelivery() {
        doThrow(new org.springframework.dao.DataAccessResourceFailureException("test failure"))
                .when(store).ingest(anyString(), anyString(), any(), any(), any());
        var event = ReputationFactConsumerTest.event("contract.settled");
        send(ReputationFactConsumerTest.message(event));
        // Three local attempts are exhausted; a fourth invocation requires broker redelivery.
        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> verify(store, atLeast(4)).ingest(anyString(), anyString(), any(), any(), any()));
        assertThat(db.queryForObject("SELECT COUNT(*) FROM dead_letter", Integer.class)).isZero();
        reset(store);
        awaitCount(1);
        assertThat(db.queryForObject("SELECT event_id FROM dead_letter", String.class)).isEqualTo(event.path("eventId").asText());
    }

    @Test void failedActionWriteRollsBackReopening() {
        var event = ReputationFactConsumerTest.event("contract.settled");
        Message message = ReputationFactConsumerTest.message(event);
        send(message);
        awaitCount(1);
        String eventId = event.path("eventId").asText();
        db.update("UPDATE dead_letter SET status='REPLAYED' WHERE event_id=?", eventId);
        ReputationDatabaseFixture.ADMIN.execute("REVOKE INSERT ON reputation_db.dead_letter_action FROM 'reputation_runtime'@'%'");
        try {
            assertThatThrownBy(() -> store.ingest(QUEUE, "contract.settled", message.getBody(), new byte[0], codec.parse(message.getBody())))
                    .isInstanceOf(org.springframework.dao.DataAccessException.class);
            var row = db.queryForMap("SELECT status, failure_count FROM dead_letter WHERE event_id=?", eventId);
            assertThat(row.get("status")).isEqualTo("REPLAYED");
            assertThat(((Number) row.get("failure_count")).intValue()).isEqualTo(1);
            assertThat(db.queryForObject("SELECT COUNT(*) FROM dead_letter_action", Integer.class)).isZero();
        } finally {
            ReputationDatabaseFixture.ADMIN.execute("GRANT INSERT ON reputation_db.dead_letter_action TO 'reputation_runtime'@'%'");
        }
        assertThatThrownBy(() -> db.update("UPDATE dead_letter_action SET reason='changed'"))
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
        assertThatThrownBy(() -> db.update("DELETE FROM dead_letter_action"))
                .isInstanceOf(org.springframework.dao.DataAccessException.class);
    }

    private void send(Message message) { rabbit.send("agricontract.reputation.dlx", "contract.settled", message); }
    private void awaitCount(int count) {
        await().atMost(Duration.ofSeconds(20)).untilAsserted(() ->
                assertThat(db.queryForObject("SELECT COUNT(*) FROM dead_letter", Integer.class)).isEqualTo(count));
    }
}
