package com.agricontract.reputation.infrastructure;

import com.agricontract.eventing.EventEnvelopeCodec;
import com.agricontract.reputation.infrastructure.messaging.ReputationFactConsumerTest;
import com.agricontract.reputation.infrastructure.persistence.JdbcDeadLetterStore;
import com.rabbitmq.client.impl.ValueWriter;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.GenericContainer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {"spring.rabbitmq.listener.simple.auto-startup=false", "reputation.dlq-monitor.enabled=false",
        "gateway.internal-secret=dlq-api-test-secret"})
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class DeadLetterApiMySqlRabbitTest {
    private static final String ROOT = "/api/v1/admin/dlq/reputation/messages";
    private static final String QUEUE = "reputation-svc.contract.settled";
    private static final String REMEDY_QUEUE = "reputation-svc.remedy.finalized";
    private static final String REASON = "A sufficiently detailed reason";
    private static final GenericContainer<?> BROKER = new GenericContainer<>("rabbitmq:3.13-management").withExposedPorts(5672)
            .waitingFor(org.testcontainers.containers.wait.strategy.Wait.forLogMessage(".*Server startup complete.*\\n", 1));
    static { BROKER.start(); }
    @DynamicPropertySource static void properties(DynamicPropertyRegistry registry) {
        ReputationDatabaseFixture.properties(registry);
        registry.add("spring.rabbitmq.host", BROKER::getHost);
        registry.add("spring.rabbitmq.port", () -> BROKER.getMappedPort(5672));
        registry.add("spring.rabbitmq.username", () -> "guest");
        registry.add("spring.rabbitmq.password", () -> "guest");
    }
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired JdbcDeadLetterStore store;
    @Autowired EventEnvelopeCodec codec;
    @Autowired RabbitTemplate rabbit;
    @Autowired AmqpAdmin admin;
    @Autowired com.agricontract.reputation.infrastructure.messaging.StaffAccountChangedConsumer staffConsumer;
    @Autowired org.springframework.amqp.rabbit.listener.RabbitListenerEndpointRegistry listeners;
    @SpyBean com.agricontract.reputation.infrastructure.messaging.DeadLetterPublisher publisher;
    @SpyBean com.agricontract.reputation.infrastructure.messaging.ReputationFactConsumer factConsumer;

    @BeforeEach void clean() {
        org.mockito.Mockito.reset(publisher, factConsumer);
        ReputationDatabaseFixture.ADMIN.update("DELETE FROM dead_letter_command");
        ReputationDatabaseFixture.ADMIN.update("DELETE FROM dead_letter_action");
        ReputationDatabaseFixture.ADMIN.update("DELETE FROM dead_letter");
        ReputationDatabaseFixture.ADMIN.update("DELETE FROM governance_staff_event_receipt");
        ReputationDatabaseFixture.ADMIN.update("DELETE FROM governance_proposer_mutex");
        ReputationDatabaseFixture.ADMIN.update("DELETE FROM completed_contract_fact");
        admin.purgeQueue(QUEUE, false);
        admin.purgeQueue(QUEUE + ".dlq", false);
        admin.purgeQueue(REMEDY_QUEUE, false);
    }

    @Test void proposalRequiresDifferentAdminAndConfirmedReplayPreservesBytes() throws Exception {
        var event = ReputationFactConsumerTest.event("contract.settled");
        var message = ReputationFactConsumerTest.message(event);
        String id = insert(REMEDY_QUEUE, "remedy.finalized", message.getBody());
        String maker = UUID.randomUUID().toString(), adminId = UUID.randomUUID().toString();
        String proposalKey = UUID.randomUUID().toString();
        postAction(id, "replay", maker, "OPERATOR,ADMIN", proposalKey, "{\"reason\":\"" + REASON + "\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PROPOSED"))
                .andExpect(jsonPath("$.body").doesNotExist());
        postAction(id, "replay", maker, "OPERATOR,ADMIN", proposalKey, "{\"reason\":\"" + REASON + "\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PROPOSED"));
        postAction(id, "decision", maker, "OPERATOR,ADMIN", UUID.randomUUID().toString(), "{\"approve\":true,\"reason\":\"" + REASON + "\"}")
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SAME_ACTOR"));
        String decisionKey = UUID.randomUUID().toString();
        postAction(id, "decision", adminId, "ADMIN", decisionKey, "{\"approve\":true,\"reason\":\"" + REASON + "\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REPLAYED"));
        var replay = rabbit.receive(REMEDY_QUEUE, 5000);
        assertThat(replay).isNotNull();
        assertThat(replay.getBody()).isEqualTo(message.getBody());
        assertThat(replay.getMessageProperties().getHeader("x-original-routing-key").toString()).isEqualTo("remedy.finalized");
        assertThat((byte[]) replay.getMessageProperties().getHeader("opaque")).containsExactly(0, -1, 42);
        postAction(id, "decision", adminId, "ADMIN", decisionKey, "{\"approve\":true,\"reason\":\"" + REASON + "\"}")
                .andExpect(status().isOk());
        assertThat(rabbit.receive(REMEDY_QUEUE)).isNull();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM dead_letter_action WHERE dead_letter_id=?", Integer.class, id)).isEqualTo(3);
    }

    @Test void listAuthorizationAndMalformedParking() throws Exception {
        store.ingest(QUEUE, "contract.settled", new byte[]{1, 2}, headers(), null);
        String id = db.queryForObject("SELECT dead_letter_id FROM dead_letter", String.class);
        String operator = UUID.randomUUID().toString();
        mvc.perform(get(ROOT).header("X-Gateway-Secret", "dlq-api-test-secret").header("X-User-Id", operator).header("X-User-Role", "BUYER"))
                .andExpect(status().isForbidden());
        mvc.perform(get(ROOT).header("X-Gateway-Secret", "dlq-api-test-secret").header("X-User-Id", operator).header("X-User-Role", "ADMIN"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].body").doesNotExist());
        postAction(id, "replay", operator, "OPERATOR", UUID.randomUUID().toString(), "{\"reason\":\"" + REASON + "\"}")
                .andExpect(status().isConflict());
        postAction(id, "park", operator, "OPERATOR", UUID.randomUUID().toString(), "{\"reason\":\"" + REASON + "\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PARKED"));
    }

    @Test void unroutablePublishRollsBackStateAndReceipt() throws Exception {
        var message = ReputationFactConsumerTest.message(ReputationFactConsumerTest.event("contract.settled"));
        String id = insert(QUEUE, "contract.settled", message.getBody());
        admin.deleteQueue(QUEUE);
        try {
            postAction(id, "replay", UUID.randomUUID().toString(), "OPERATOR", UUID.randomUUID().toString(), "{\"reason\":\"" + REASON + "\"}")
                    .andExpect(status().isServiceUnavailable());
            assertThat(db.queryForObject("SELECT status FROM dead_letter WHERE dead_letter_id=?", String.class, id)).isEqualTo("OPEN");
            assertThat(db.queryForObject("SELECT COUNT(*) FROM dead_letter_command", Integer.class)).isZero();
            assertThat(db.queryForObject("SELECT COUNT(*) FROM dead_letter_action", Integer.class)).isZero();
        } finally {
            admin.declareQueue(QueueBuilder.durable(QUEUE).deadLetterExchange("agricontract.reputation.dlx").build());
        }
    }

    @Test void failureArrivingDuringConfirmedReplayReopensTheSameRecord() throws Exception {
        var message = ReputationFactConsumerTest.message(ReputationFactConsumerTest.event("contract.settled"));
        String id = insert(QUEUE, "contract.settled", message.getBody());
        var entered = new java.util.concurrent.CountDownLatch(1);
        var release = new java.util.concurrent.CountDownLatch(1);
        org.mockito.Mockito.doAnswer(call -> {
            entered.countDown();
            if (!release.await(10, java.util.concurrent.TimeUnit.SECONDS)) throw new IllegalStateException();
            return call.callRealMethod();
        }).when(publisher).publish(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
        var executor = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            var replay = executor.submit(() -> postAction(id, "replay", UUID.randomUUID().toString(), "OPERATOR",
                    UUID.randomUUID().toString(), "{\"reason\":\"" + REASON + "\"}").andExpect(status().isOk()));
            assertThat(entered.await(10, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
            var failure = executor.submit(() -> {
                store.ingest(QUEUE, "contract.settled", message.getBody(), headers(), codec.parse(message.getBody()));
                return null;
            });
            org.awaitility.Awaitility.await().during(java.time.Duration.ofMillis(300)).atMost(java.time.Duration.ofSeconds(2))
                    .until(() -> !failure.isDone());
            release.countDown();
            replay.get(10, java.util.concurrent.TimeUnit.SECONDS);
            failure.get(10, java.util.concurrent.TimeUnit.SECONDS);
            var row = db.queryForMap("SELECT status, failure_count FROM dead_letter WHERE dead_letter_id=?", id);
            assertThat(row.get("status")).isEqualTo("OPEN");
            assertThat(((Number) row.get("failure_count")).intValue()).isEqualTo(2);
            assertThat(db.queryForObject("SELECT COUNT(*) FROM dead_letter WHERE event_id=?", Integer.class,
                    codec.parse(message.getBody()).eventId().toString())).isEqualTo(1);
        } finally {
            release.countDown();
            executor.shutdownNow();
        }
    }

    @Test void sensitiveQueueCannotBeDowngradedByOriginalRoutingHeader() throws Exception {
        var message = ReputationFactConsumerTest.message(ReputationFactConsumerTest.event("contract.settled"));
        String id = insert(REMEDY_QUEUE, "contract.settled", message.getBody());
        postAction(id, "replay", UUID.randomUUID().toString(), "OPERATOR", UUID.randomUUID().toString(),
                "{\"reason\":\"" + REASON + "\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.approvalRequired").value(true))
                .andExpect(jsonPath("$.status").value("PROPOSED"));
    }

    @Test void refusalReturnsProposalToOpenAndRoleChecksAreEnforced() throws Exception {
        var message = ReputationFactConsumerTest.message(ReputationFactConsumerTest.event("contract.settled"));
        String id = insert(REMEDY_QUEUE, "remedy.finalized", message.getBody());
        String maker = UUID.randomUUID().toString(), checker = UUID.randomUUID().toString();
        String key = UUID.randomUUID().toString();
        postAction(id, "replay", maker, "OPERATOR", key, "{\"reason\":\"" + REASON + "\"}")
                .andExpect(status().isOk());
        postAction(id, "replay", maker, "OPERATOR", key, "{\"reason\":\"A different detailed reason\"}")
                .andExpect(status().isConflict());
        postAction(id, "decision", checker, "OPERATOR", UUID.randomUUID().toString(),
                "{\"approve\":false,\"reason\":\"" + REASON + "\"}").andExpect(status().isForbidden());
        postAction(id, "decision", checker, "ADMIN", UUID.randomUUID().toString(),
                "{\"approve\":false,\"reason\":\"" + REASON + "\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("OPEN"));
        assertThat(rabbit.receive(REMEDY_QUEUE)).isNull();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM dead_letter_action WHERE action_type='REJECTED'", Integer.class)).isEqualTo(1);
    }

    @Test void staffLockCancelsOnlyThatMakersProposalsOnceAndUnlockRestoresNothing() throws Exception {
        var message = ReputationFactConsumerTest.message(ReputationFactConsumerTest.event("contract.settled"));
        String id = insert(REMEDY_QUEUE, "remedy.finalized", message.getBody());
        String maker = UUID.randomUUID().toString();
        postAction(id, "replay", maker, "OPERATOR", UUID.randomUUID().toString(), "{\"reason\":\"" + REASON + "\"}")
                .andExpect(status().isOk());
        var otherMessage = ReputationFactConsumerTest.message(ReputationFactConsumerTest.event("contract.settled"));
        var otherEvent = codec.parse(otherMessage.getBody());
        store.ingest(REMEDY_QUEUE, "remedy.finalized", otherMessage.getBody(), headers(), otherEvent);
        String otherId = db.queryForObject("SELECT dead_letter_id FROM dead_letter WHERE event_id=?", String.class, otherEvent.eventId().toString());
        postAction(otherId, "replay", UUID.randomUUID().toString(), "OPERATOR", UUID.randomUUID().toString(),
                "{\"reason\":\"" + REASON + "\"}").andExpect(status().isOk());
        var lock = staffEvent(maker, UUID.randomUUID(), "LOCKED");
        staffConsumer.accept(lock);
        staffConsumer.accept(lock);
        staffConsumer.accept(staffEvent(maker, UUID.randomUUID(), "UNLOCKED"));
        var row = db.queryForMap("SELECT status, proposed_by, last_reason FROM dead_letter WHERE dead_letter_id=?", id);
        assertThat(row.get("status")).isEqualTo("OPEN");
        assertThat(row.get("proposed_by")).isNull();
        assertThat(row.get("last_reason")).isEqualTo("PROPOSER_LOCKED");
        assertThat(db.queryForObject("SELECT status FROM dead_letter WHERE dead_letter_id=?", String.class, otherId)).isEqualTo("PROPOSED");
        assertThat(db.queryForObject("SELECT COUNT(*) FROM dead_letter_action WHERE dead_letter_id=? AND action_type='CANCELLED'", Integer.class, id)).isEqualTo(1);
        assertThat(db.queryForObject("SELECT event_id FROM dead_letter_action WHERE dead_letter_id=? AND action_type='CANCELLED'", String.class, id))
                .isEqualTo(codec.parse(message.getBody()).eventId().toString());
        postAction(id, "decision", UUID.randomUUID().toString(), "ADMIN", UUID.randomUUID().toString(),
                "{\"approve\":true,\"reason\":\"" + REASON + "\"}").andExpect(status().isConflict());
    }

    @Test void cancellationAndReceiptRollBackWhenHistoryCannotBeWritten() throws Exception {
        var message = ReputationFactConsumerTest.message(ReputationFactConsumerTest.event("contract.settled"));
        String id = insert(REMEDY_QUEUE, "remedy.finalized", message.getBody());
        String maker = UUID.randomUUID().toString();
        postAction(id, "replay", maker, "OPERATOR", UUID.randomUUID().toString(), "{\"reason\":\"" + REASON + "\"}")
                .andExpect(status().isOk());
        UUID eventId = UUID.randomUUID();
        var lock = staffEvent(maker, eventId, "LOCKED");
        ReputationDatabaseFixture.ADMIN.execute("REVOKE INSERT ON reputation_db.dead_letter_action FROM 'reputation_runtime'@'%'");
        try {
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> staffConsumer.accept(lock))
                    .isInstanceOf(org.springframework.dao.DataAccessException.class);
            assertThat(db.queryForObject("SELECT status FROM dead_letter WHERE dead_letter_id=?", String.class, id)).isEqualTo("PROPOSED");
            assertThat(db.queryForObject("SELECT COUNT(*) FROM governance_staff_event_receipt WHERE event_id=?", Integer.class, eventId.toString())).isZero();
        } finally {
            ReputationDatabaseFixture.ADMIN.execute("GRANT INSERT ON reputation_db.dead_letter_action TO 'reputation_runtime'@'%'");
        }
        staffConsumer.accept(lock);
        assertThat(db.queryForObject("SELECT status FROM dead_letter WHERE dead_letter_id=?", String.class, id)).isEqualTo("OPEN");
    }

    @Test void approvalAndStaffLockAreSerialized() throws Exception {
        var message = ReputationFactConsumerTest.message(ReputationFactConsumerTest.event("contract.settled"));
        String id = insert(REMEDY_QUEUE, "remedy.finalized", message.getBody());
        String maker = UUID.randomUUID().toString();
        postAction(id, "replay", maker, "OPERATOR", UUID.randomUUID().toString(), "{\"reason\":\"" + REASON + "\"}")
                .andExpect(status().isOk());
        var entered = new java.util.concurrent.CountDownLatch(1);
        var release = new java.util.concurrent.CountDownLatch(1);
        org.mockito.Mockito.doAnswer(call -> {
            entered.countDown();
            if (!release.await(10, java.util.concurrent.TimeUnit.SECONDS)) throw new IllegalStateException();
            return call.callRealMethod();
        }).when(publisher).publish(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any());
        var executor = java.util.concurrent.Executors.newFixedThreadPool(2);
        try {
            var approval = executor.submit(() -> postAction(id, "decision", UUID.randomUUID().toString(), "ADMIN",
                    UUID.randomUUID().toString(), "{\"approve\":true,\"reason\":\"" + REASON + "\"}").andExpect(status().isOk()));
            assertThat(entered.await(10, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
            var lock = executor.submit(() -> { staffConsumer.accept(staffEvent(maker, UUID.randomUUID(), "LOCKED")); return null; });
            org.awaitility.Awaitility.await().during(java.time.Duration.ofMillis(300)).atMost(java.time.Duration.ofSeconds(2))
                    .until(() -> !lock.isDone());
            release.countDown();
            approval.get(10, java.util.concurrent.TimeUnit.SECONDS);
            lock.get(10, java.util.concurrent.TimeUnit.SECONDS);
            assertThat(db.queryForObject("SELECT status FROM dead_letter WHERE dead_letter_id=?", String.class, id)).isEqualTo("REPLAYED");
            assertThat(db.queryForObject("SELECT COUNT(*) FROM dead_letter_action WHERE dead_letter_id=? AND action_type='CANCELLED'", Integer.class, id)).isZero();
        } finally { release.countDown(); executor.shutdownNow(); }
    }

    @Test void monitorCountsStoredPendingAndBrokerBacklog() throws Exception {
        for (String status : java.util.List.of("OPEN", "PROPOSED", "PARKED", "REPLAYED")) {
            var message = ReputationFactConsumerTest.message(ReputationFactConsumerTest.event("contract.settled"));
            var event = codec.parse(message.getBody());
            store.ingest(QUEUE, "contract.settled", message.getBody(), headers(), event);
            db.update("UPDATE dead_letter SET status=? WHERE event_id=?", status, event.eventId().toString());
        }
        rabbit.send("agricontract.reputation.dlx", "contract.settled",
                new org.springframework.amqp.core.Message(new byte[]{1}, new org.springframework.amqp.core.MessageProperties()));
        var logger = (ch.qos.logback.classic.Logger) org.slf4j.LoggerFactory.getLogger(
                com.agricontract.reputation.infrastructure.messaging.DlqMonitor.class);
        var logs = new ch.qos.logback.core.read.ListAppender<ch.qos.logback.classic.spi.ILoggingEvent>();
        logs.start(); logger.addAppender(logs);
        try {
            var factory = (org.springframework.amqp.rabbit.connection.CachingConnectionFactory) rabbit.getConnectionFactory();
            new com.agricontract.reputation.infrastructure.messaging.DlqMonitor(factory.getRabbitConnectionFactory(), 3000, 300000, db)
                    .checkDlqDepth();
            assertThat(logs.list).extracting(ch.qos.logback.classic.spi.ILoggingEvent::getFormattedMessage)
                    .contains("event=reputation_dead_letters_pending messageCount=2",
                            "event=reputation_dlq_nonempty queue=" + QUEUE + ".dlq messageCount=1");
        } finally { logger.detachAppender(logs); logs.stop(); }
    }

    private org.springframework.amqp.core.Message staffEvent(String user, UUID id, String action) {
        var json = new com.fasterxml.jackson.databind.ObjectMapper();
        var event = json.createObjectNode();
        event.put("eventId", id.toString()); event.put("eventType", "user.staff_account_changed");
        event.put("eventVersion", 1); event.put("occurredAt", "2026-12-01T00:00:00Z");
        event.put("producer", "user-service"); event.put("aggregateId", user);
        var payload = event.putObject("payload");
        payload.put("userId", user); payload.put("role", "OPERATOR"); payload.put("action", action);
        payload.put("actorUserId", UUID.randomUUID().toString()); payload.put("reason", "staff account action");
        payload.put("occurredAt", "2026-12-01T00:00:00Z");
        return ReputationFactConsumerTest.message(event);
    }

    @Test void apiReplayOfAnAlreadyProcessedEventIsSkippedByTheOriginalConsumer() throws Exception {
        var event = ReputationFactConsumerTest.event("contract.settled");
        var message = ReputationFactConsumerTest.message(event);
        factConsumer.completed(message);
        assertThat(db.queryForObject("SELECT COUNT(*) FROM completed_contract_fact", Integer.class)).isEqualTo(1);
        String id = insert(QUEUE, "contract.settled", message.getBody());
        postAction(id, "replay", UUID.randomUUID().toString(), "OPERATOR", UUID.randomUUID().toString(),
                "{\"reason\":\"" + REASON + "\"}").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REPLAYED"));
        var listener = listeners.getListenerContainers().stream()
                .map(c -> (org.springframework.amqp.rabbit.listener.AbstractMessageListenerContainer) c)
                .filter(c -> java.util.Arrays.asList(c.getQueueNames()).contains(QUEUE)).findFirst().orElseThrow();
        var finished = new java.util.concurrent.CountDownLatch(1);
        var error = new java.util.concurrent.atomic.AtomicReference<Throwable>();
        org.mockito.Mockito.doAnswer(call -> {
            try { return call.callRealMethod(); }
            catch (Throwable failure) { error.set(failure); throw failure; }
            finally { finished.countDown(); }
        }).when(factConsumer).completed(org.mockito.ArgumentMatchers.any());
        try {
            listener.start();
            assertThat(finished.await(15, java.util.concurrent.TimeUnit.SECONDS)).isTrue();
            assertThat(error.get()).isNull();
            org.awaitility.Awaitility.await().atMost(java.time.Duration.ofSeconds(10)).untilAsserted(() ->
                    assertThat(admin.getQueueInfo(QUEUE).getMessageCount()).isZero());
            assertThat(db.queryForObject("SELECT COUNT(*) FROM completed_contract_fact", Integer.class)).isEqualTo(1);
            assertThat(db.queryForObject("SELECT source_event_id FROM completed_contract_fact", String.class)).isEqualTo(event.path("eventId").asText());
            assertThat(admin.getQueueInfo(QUEUE + ".dlq").getMessageCount()).isZero();
        } finally { listener.stop(); }
    }

    private String insert(String queue, String routingKey, byte[] body) throws Exception {
        store.ingest(queue, routingKey, body, headers(), codec.parse(body));
        return db.queryForObject("SELECT dead_letter_id FROM dead_letter", String.class);
    }
    private byte[] headers() throws Exception {
        var out = new ByteArrayOutputStream();
        new ValueWriter(new DataOutputStream(out)).writeTable(Map.of("opaque", new byte[]{0, -1, 42}));
        return out.toByteArray();
    }
    private org.springframework.test.web.servlet.ResultActions postAction(String id, String action, String actor, String role,
            String key, String body) throws Exception {
        return mvc.perform(post(ROOT + "/" + id + "/" + action).header("X-Gateway-Secret", "dlq-api-test-secret")
                .header("X-User-Id", actor).header("X-User-Role", role).header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON).content(body));
    }
}
