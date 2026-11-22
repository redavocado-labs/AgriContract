package com.agricontract.inspection;

import static org.assertj.core.api.Assertions.assertThat;
import com.agricontract.eventing.EventEnvelopeCodec;
import com.agricontract.eventing.outbox.OutboxPoller;
import com.agricontract.eventing.outbox.OutboxWriter;
import com.agricontract.inspection.application.usecase.InitiateLevel2Inspection.*;
import com.agricontract.inspection.infrastructure.messaging.Level2CommissionOutbox;
import com.agricontract.inspection.infrastructure.persistence.JdbcLevel2Commissions;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.containers.RabbitMQContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.DockerClientFactory;

/** Controlled queues demonstrate producer routing, not downstream consumer behavior. */
@Testcontainers
class Level2OutboxDeliveryIntegrationTest {
    @Container static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0.42");
    @Container static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:3.13-alpine");

    @Test void brokerOutageKeepsRowsAndRecoveryPublishesTheOriginalEvents() {
        Flyway.configure().dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword()).load().migrate();
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        var jdbc = new JdbcTemplate(ds);
        var tx = new TransactionTemplate(new DataSourceTransactionManager(ds));
        var codec = new EventEnvelopeCodec();
        var commission = new Commission(UUID.randomUUID().toString(), UUID.randomUUID().toString(), "Example",
                Instant.parse("2026-01-01T00:00:00Z"), new Verification(VerificationType.HARDCODED_MAJOR, null, null, null));
        tx.executeWithoutResult(status -> {
            new JdbcLevel2Commissions(jdbc).insert(commission);
            new Level2CommissionOutbox(new OutboxWriter(jdbc, codec)).append(commission,
                    List.of(new Recipient(UUID.randomUUID().toString(), "buyer@example.org", "BUYER"),
                            new Recipient(UUID.randomUUID().toString(), "seller@example.org", "SELLER"),
                            new Recipient(null, "org@example.org", "INSPECTOR")), "intake@example.org", UUID.randomUUID().toString());
        });
        var ids = jdbc.queryForList("SELECT event_id FROM event_outbox WHERE aggregate_id=? ORDER BY id", String.class, commission.id());
        var connection = new CachingConnectionFactory(RABBIT.getHost(), RABBIT.getAmqpPort());
        connection.setUsername(RABBIT.getAdminUsername()); connection.setPassword(RABBIT.getAdminPassword());
        connection.setPublisherConfirmType(CachingConnectionFactory.ConfirmType.CORRELATED); connection.setPublisherReturns(true);
        var admin = new RabbitAdmin(connection);
        try {
            var exchange = new TopicExchange("agricontract.inspection", true, false);
            var audit = new Queue("test.level2.outage.audit"); var notification = new Queue("test.level2.outage.notification");
            admin.declareExchange(exchange); admin.declareQueue(audit); admin.declareQueue(notification);
            admin.declareBinding(BindingBuilder.bind(audit).to(exchange).with("inspection.level2_commissioned"));
            admin.declareBinding(BindingBuilder.bind(notification).to(exchange).with("notification.level2_commission_requested"));
            var sender = new RabbitTemplate(connection); sender.setMandatory(true); sender.setReturnsCallback(returned -> { });
            var poller = new OutboxPoller(jdbc, sender, tx, exchange.getName(), 10, Duration.ofSeconds(2));
            var docker = DockerClientFactory.instance().client();
            docker.pauseContainerCmd(RABBIT.getContainerId()).exec();
            try { poller.poll(); } finally { docker.unpauseContainerCmd(RABBIT.getContainerId()).exec(); }
            assertThat(jdbc.queryForList("SELECT status FROM event_outbox WHERE aggregate_id=? ORDER BY id", String.class, commission.id()))
                    .containsExactly("PENDING", "PENDING");
            assertThat(jdbc.queryForObject("SELECT attempts FROM event_outbox WHERE event_id=?", Integer.class, ids.get(0))).isEqualTo(1);
            connection.resetConnection();
            poller.poll();
            assertThat(jdbc.queryForList("SELECT status FROM event_outbox WHERE aggregate_id=? ORDER BY id", String.class, commission.id()))
                    .containsExactly("PUBLISHED", "PUBLISHED");
            var first = sender.receive(audit.getName(), 5000); var second = sender.receive(notification.getName(), 5000);
            assertThat(first).isNotNull(); assertThat(second).isNotNull();
            assertThat(codec.parse(first.getBody()).eventId().toString()).isEqualTo(ids.get(0));
            assertThat(codec.parse(second.getBody()).eventId().toString()).isEqualTo(ids.get(1));
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM level2_inspection_commission WHERE commission_id=?", Integer.class, commission.id())).isEqualTo(1);
        } finally {
            admin.deleteQueue("test.level2.outage.audit");
            admin.deleteQueue("test.level2.outage.notification");
            connection.destroy();
        }
    }

    @Test void unroutableRowsRetryWithSameIdentityWithoutCreatingAnotherCommission() {
        Flyway.configure().dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword()).load().migrate();
        var ds = new DriverManagerDataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        var jdbc = new JdbcTemplate(ds);
        var tx = new TransactionTemplate(new DataSourceTransactionManager(ds));
        var codec = new EventEnvelopeCodec();
        var c = new Commission(UUID.randomUUID().toString(), UUID.randomUUID().toString(), "Example",
                Instant.parse("2026-01-01T00:00:00Z"), new Verification(VerificationType.HARDCODED_MAJOR, null, null, null));
        tx.executeWithoutResult(s -> {
            new JdbcLevel2Commissions(jdbc).insert(c);
            new Level2CommissionOutbox(new OutboxWriter(jdbc, codec)).append(c,
                    List.of(new Recipient(UUID.randomUUID().toString(), "buyer@example.org", "BUYER"),
                            new Recipient(UUID.randomUUID().toString(), "seller@example.org", "SELLER"),
                            new Recipient(null, "org@example.org", "INSPECTOR")), "intake@example.org", UUID.randomUUID().toString());
        });
        var ids = jdbc.queryForList("SELECT event_id FROM event_outbox WHERE aggregate_id=? ORDER BY id", String.class, c.id());
        var connection = new CachingConnectionFactory(RABBIT.getHost(), RABBIT.getAmqpPort());
        connection.setUsername(RABBIT.getAdminUsername()); connection.setPassword(RABBIT.getAdminPassword());
        connection.setPublisherConfirmType(CachingConnectionFactory.ConfirmType.CORRELATED); connection.setPublisherReturns(true);
        try {
            var admin = new RabbitAdmin(connection);
            var exchange = new TopicExchange("agricontract.inspection", true, false);
            var audit = new Queue("test.level2.audit"); var notification = new Queue("test.level2.notification");
            admin.declareExchange(exchange); admin.declareQueue(audit); admin.declareQueue(notification);
            var sender = new RabbitTemplate(connection); sender.setMandatory(true); sender.setReturnsCallback(returned -> { });
            var poller = new OutboxPoller(jdbc, sender, tx, exchange.getName(), 10, Duration.ofSeconds(5));
            poller.poll();
            assertThat(jdbc.queryForList("SELECT status FROM event_outbox WHERE aggregate_id=? ORDER BY id", String.class, c.id())).containsExactly("PENDING", "PENDING");
            assertThat(jdbc.queryForObject("SELECT attempts FROM event_outbox WHERE event_id=?", Integer.class, ids.get(0))).isEqualTo(1);
            admin.declareBinding(BindingBuilder.bind(audit).to(exchange).with("inspection.level2_commissioned"));
            poller.poll();
            assertThat(jdbc.queryForList("SELECT status FROM event_outbox WHERE aggregate_id=? ORDER BY id", String.class, c.id())).containsExactly("PUBLISHED", "PENDING");
            admin.declareBinding(BindingBuilder.bind(notification).to(exchange).with("notification.level2_commission_requested"));
            poller.poll(); poller.poll();
            assertThat(jdbc.queryForList("SELECT status FROM event_outbox WHERE aggregate_id=? ORDER BY id", String.class, c.id())).containsExactly("PUBLISHED", "PUBLISHED");
            var first = sender.receive(audit.getName(), 5000); var second = sender.receive(notification.getName(), 5000);
            assertThat(first).isNotNull(); assertThat(second).isNotNull();
            assertThat(codec.parse(first.getBody()).eventId().toString()).isEqualTo(ids.get(0));
            assertThat(codec.parse(second.getBody()).eventId().toString()).isEqualTo(ids.get(1));
            assertThat(first.getMessageProperties().getReceivedRoutingKey()).isEqualTo("inspection.level2_commissioned");
            assertThat(second.getMessageProperties().getReceivedRoutingKey()).isEqualTo("notification.level2_commission_requested");
            assertThat(sender.receive(audit.getName())).isNull(); assertThat(sender.receive(notification.getName())).isNull();
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM level2_inspection_commission WHERE commission_id=?", Integer.class, c.id())).isEqualTo(1);
        } finally { connection.destroy(); }
    }
}
