package com.agricontract.inspection;

import com.agricontract.eventing.EventEnvelope;
import com.agricontract.eventing.EventEnvelopeCodec;
import com.agricontract.inspection.infrastructure.config.AssignmentRabbitConfiguration;
import com.agricontract.inspection.infrastructure.messaging.StaffAccountChangedConsumer;
import com.agricontract.inspection.infrastructure.persistence.JdbcDeadLetterStore;
import com.rabbitmq.client.impl.ValueWriter;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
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
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {"SERVICE_INTERNAL_SECRET=test-service-secret", "GATEWAY_INTERNAL_SECRET=test-gateway-secret",
        "VIETNAM_HOLIDAYS=2026-01-01", "inspection.assignment.scheduler-enabled=false", "inspection.dlq-monitor.enabled=false",
        "agricontract.eventing.outbox.enabled=false", "spring.rabbitmq.listener.simple.auto-startup=false"})
@AutoConfigureMockMvc
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class DeadLetterApiMySqlRabbitTest {
    static final String ROOT = "/api/v1/admin/dlq/inspection/messages";
    static final String QUEUE = AssignmentRabbitConfiguration.QUEUE;
    static final String STAFF = AssignmentRabbitConfiguration.STAFF_QUEUE;
    static final String REASON = "A sufficiently detailed reason";
    @DynamicPropertySource static void properties(DynamicPropertyRegistry registry) {
        DeadLetterIngestionMySqlRabbitTest.properties(registry);
    }
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate db;
    @Autowired JdbcDeadLetterStore store;
    @Autowired EventEnvelopeCodec codec;
    @Autowired RabbitTemplate rabbit;
    @Autowired AmqpAdmin admin;
    @Autowired StaffAccountChangedConsumer staffConsumer;
    @Autowired org.springframework.amqp.rabbit.listener.RabbitListenerEndpointRegistry listeners;
    @SpyBean com.agricontract.inspection.application.usecase.HandleLevel15AssignmentCommand assignmentHandler;
    @SpyBean com.agricontract.inspection.infrastructure.messaging.DeadLetterPublisher publisher;

    @BeforeEach void clean() {
        reset(publisher, assignmentHandler);
        var adminDb = DeadLetterIngestionMySqlRabbitTest.ADMIN;
        adminDb.update("DELETE FROM dead_letter_command");
        adminDb.update("DELETE FROM dead_letter_action");
        adminDb.update("DELETE FROM dead_letter");
        adminDb.update("DELETE FROM dead_letter_proposer_mutex");
        adminDb.update("DELETE FROM processed_event");
        admin.purgeQueue(QUEUE, false); admin.purgeQueue(STAFF, false); admin.purgeQueue(QUEUE + ".dlq", false);
    }

    @Test void makerCheckerPreservesMessageAndEnforcesIdempotencyAndRoles() throws Exception {
        var event = event(); byte[] body = body(event);
        String id = insert(STAFF, AssignmentRabbitConfiguration.STAFF_KEY, body);
        String maker = UUID.randomUUID().toString(), checker = UUID.randomUUID().toString(), key = UUID.randomUUID().toString();
        action(id, "replay", maker, "OPERATOR,ADMIN", key, reason())
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PROPOSED"))
                .andExpect(jsonPath("$.body").doesNotExist());
        action(id, "replay", maker, "OPERATOR,ADMIN", key, reason()).andExpect(status().isOk());
        action(id, "decision", maker, "OPERATOR,ADMIN", UUID.randomUUID().toString(), decision(true))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SAME_ACTOR"));
        action(id, "decision", checker, "OPERATOR", UUID.randomUUID().toString(), decision(true)).andExpect(status().isForbidden());
        String decisionKey = UUID.randomUUID().toString();
        action(id, "decision", checker, "ADMIN", decisionKey, decision(true))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REPLAYED"));
        Message replay = rabbit.receive(STAFF, 5000);
        assertThat(replay).isNotNull(); assertThat(replay.getBody()).isEqualTo(body);
        assertThat(codec.parse(replay.getBody()).eventId()).isEqualTo(event.eventId());
        assertThat(replay.getMessageProperties().getHeader("x-original-routing-key").toString()).isEqualTo(AssignmentRabbitConfiguration.STAFF_KEY);
        assertThat((byte[]) replay.getMessageProperties().getHeader("opaque")).containsExactly(0, -1, 42);
        action(id, "decision", checker, "ADMIN", decisionKey, decision(true)).andExpect(status().isOk());
        assertThat(rabbit.receive(STAFF)).isNull();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM dead_letter_action WHERE dead_letter_id=?", Integer.class, id)).isEqualTo(3);
    }

    @Test void ordinaryReplayMalformedParkingListAndUnroutableRollback() throws Exception {
        String maker = UUID.randomUUID().toString();
        byte[] body = body(event()); String id = insert(QUEUE, AssignmentRabbitConfiguration.KEY, body);
        mvc.perform(get(ROOT).header("X-Gateway-Secret", "test-gateway-secret").header("X-User-Id", maker).header("X-User-Role", "ADMIN"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content[0].body").doesNotExist());
        mvc.perform(get(ROOT).header("X-Gateway-Secret", "test-gateway-secret").header("X-User-Id", maker).header("X-User-Role", "BUYER"))
                .andExpect(status().isForbidden());
        admin.deleteQueue(QUEUE);
        try {
            action(id, "replay", maker, "OPERATOR", UUID.randomUUID().toString(), reason()).andExpect(status().isServiceUnavailable());
            assertThat(db.queryForObject("SELECT status FROM dead_letter WHERE dead_letter_id=?", String.class, id)).isEqualTo("OPEN");
            assertThat(db.queryForObject("SELECT COUNT(*) FROM dead_letter_command", Integer.class)).isZero();
        } finally {
            admin.declareQueue(QueueBuilder.durable(QUEUE).deadLetterExchange(AssignmentRabbitConfiguration.DLX).build());
            for (String key : java.util.List.of(AssignmentRabbitConfiguration.KEY, AssignmentRabbitConfiguration.LEVEL2_KEY, AssignmentRabbitConfiguration.CANCEL_KEY))
                admin.declareBinding(new org.springframework.amqp.core.Binding(QUEUE, org.springframework.amqp.core.Binding.DestinationType.QUEUE,
                        "agricontract.contracts", key, null));
        }
        action(id, "replay", maker, "OPERATOR", UUID.randomUUID().toString(), reason()).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REPLAYED"));
        assertThat(rabbit.receive(QUEUE, 5000).getBody()).isEqualTo(body);
        store.ingest(QUEUE, AssignmentRabbitConfiguration.KEY, new byte[]{0, -1}, headers(), null);
        String malformed = db.queryForObject("SELECT dead_letter_id FROM dead_letter WHERE event_id IS NULL", String.class);
        action(malformed, "replay", maker, "OPERATOR", UUID.randomUUID().toString(), reason()).andExpect(status().isConflict());
        action(malformed, "park", maker, "OPERATOR", UUID.randomUUID().toString(), reason())
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PARKED"));
    }

    @Test void lockedStaffCancelsOnceAndUnlockDoesNotRestore() throws Exception {
        String maker = UUID.randomUUID().toString(); String id = insert(STAFF, AssignmentRabbitConfiguration.STAFF_KEY, body(event()));
        action(id, "replay", maker, "OPERATOR", UUID.randomUUID().toString(), reason()).andExpect(status().isOk());
        String other = insert(STAFF, AssignmentRabbitConfiguration.STAFF_KEY, body(event()));
        action(other, "replay", UUID.randomUUID().toString(), "OPERATOR", UUID.randomUUID().toString(), reason()).andExpect(status().isOk());
        Message lock = staffEvent(maker, UUID.randomUUID(), "LOCKED");
        staffConsumer.accept(lock); staffConsumer.accept(lock);
        staffConsumer.accept(staffEvent(maker, UUID.randomUUID(), "UNLOCKED"));
        assertThat(db.queryForObject("SELECT status FROM dead_letter WHERE dead_letter_id=?", String.class, id)).isEqualTo("OPEN");
        assertThat(db.queryForObject("SELECT COUNT(*) FROM dead_letter_action WHERE dead_letter_id=? AND action_type='CANCELLED'", Integer.class, id)).isEqualTo(1);
        assertThat(db.queryForObject("SELECT status FROM dead_letter WHERE dead_letter_id=?", String.class, other)).isEqualTo("PROPOSED");
        action(id, "decision", UUID.randomUUID().toString(), "ADMIN", UUID.randomUUID().toString(), decision(true)).andExpect(status().isConflict());
    }

    @Test void refusalReturnsProposalToOpenAndRejectsCommandKeyReuse() throws Exception {
        String maker = UUID.randomUUID().toString(); String id = insert(STAFF, AssignmentRabbitConfiguration.STAFF_KEY, body(event()));
        String key = UUID.randomUUID().toString();
        action(id, "replay", maker, "OPERATOR", key, reason()).andExpect(status().isOk());
        action(id, "replay", maker, "OPERATOR", key, "{\"reason\":\"A different detailed reason\"}").andExpect(status().isConflict());
        action(id, "decision", UUID.randomUUID().toString(), "ADMIN", UUID.randomUUID().toString(), decision(false))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("OPEN"));
        assertThat(rabbit.receive(STAFF)).isNull();
        assertThat(db.queryForObject("SELECT COUNT(*) FROM dead_letter_action WHERE dead_letter_id=? AND action_type='REJECTED'", Integer.class, id)).isEqualTo(1);
    }

    @Test void failedCancellationRollsBackReceiptAndState() throws Exception {
        String maker = UUID.randomUUID().toString(); String id = insert(STAFF, AssignmentRabbitConfiguration.STAFF_KEY, body(event()));
        action(id, "replay", maker, "OPERATOR", UUID.randomUUID().toString(), reason()).andExpect(status().isOk());
        UUID staffId = UUID.randomUUID(); Message lock = staffEvent(maker, staffId, "LOCKED");
        var root = DeadLetterIngestionMySqlRabbitTest.ADMIN;
        root.execute("REVOKE INSERT ON inspection_db.dead_letter_action FROM 'inspection_runtime'@'%'");
        try {
            assertThatThrownBy(() -> staffConsumer.accept(lock)).isInstanceOf(org.springframework.dao.DataAccessException.class);
            assertThat(db.queryForObject("SELECT status FROM dead_letter WHERE dead_letter_id=?", String.class, id)).isEqualTo("PROPOSED");
            assertThat(db.queryForObject("SELECT COUNT(*) FROM processed_event WHERE event_id=?", Integer.class, staffId.toString())).isZero();
        } finally { root.execute("GRANT INSERT ON inspection_db.dead_letter_action TO 'inspection_runtime'@'%'"); }
        staffConsumer.accept(lock);
        assertThat(db.queryForObject("SELECT status FROM dead_letter WHERE dead_letter_id=?", String.class, id)).isEqualTo("OPEN");
    }

    @Test void concurrentApprovalAndLockAreSerialized() throws Exception {
        String maker = UUID.randomUUID().toString(); String id = insert(STAFF, AssignmentRabbitConfiguration.STAFF_KEY, body(event()));
        action(id, "replay", maker, "OPERATOR", UUID.randomUUID().toString(), reason()).andExpect(status().isOk());
        var entered = new CountDownLatch(1); var release = new CountDownLatch(1);
        doAnswer(call -> { entered.countDown(); if (!release.await(10, TimeUnit.SECONDS)) throw new IllegalStateException(); return call.callRealMethod(); })
                .when(publisher).publish(anyString(), anyString(), any(), any());
        var executor = Executors.newFixedThreadPool(2);
        try {
            var decision = executor.submit(() -> action(id, "decision", UUID.randomUUID().toString(), "ADMIN", UUID.randomUUID().toString(), decision(true)).andExpect(status().isOk()));
            assertThat(entered.await(10, TimeUnit.SECONDS)).isTrue();
            var lock = executor.submit(() -> { staffConsumer.accept(staffEvent(maker, UUID.randomUUID(), "LOCKED")); return null; });
            org.awaitility.Awaitility.await().during(java.time.Duration.ofMillis(300)).atMost(java.time.Duration.ofSeconds(2)).until(() -> !lock.isDone());
            release.countDown(); decision.get(10, TimeUnit.SECONDS); lock.get(10, TimeUnit.SECONDS);
            assertThat(db.queryForObject("SELECT status FROM dead_letter WHERE dead_letter_id=?", String.class, id)).isEqualTo("REPLAYED");
            assertThat(db.queryForObject("SELECT COUNT(*) FROM dead_letter_action WHERE dead_letter_id=? AND action_type='CANCELLED'", Integer.class, id)).isZero();
        } finally { release.countDown(); executor.shutdownNow(); }
    }

    @Test void failedReplayArrivingDuringPublishReopensTheSameRecord() throws Exception {
        var event = event(); byte[] payload = body(event); String id = insert(QUEUE, AssignmentRabbitConfiguration.KEY, payload);
        var entered = new CountDownLatch(1); var release = new CountDownLatch(1);
        doAnswer(call -> { entered.countDown(); if (!release.await(10, TimeUnit.SECONDS)) throw new IllegalStateException(); return call.callRealMethod(); })
                .when(publisher).publish(anyString(), anyString(), any(), any());
        var executor = Executors.newFixedThreadPool(2);
        try {
            var replay = executor.submit(() -> action(id, "replay", UUID.randomUUID().toString(), "OPERATOR", UUID.randomUUID().toString(), reason()).andExpect(status().isOk()));
            assertThat(entered.await(10, TimeUnit.SECONDS)).isTrue();
            var failed = executor.submit(() -> { store.ingest(QUEUE, AssignmentRabbitConfiguration.KEY, payload, headers(), event); return null; });
            org.awaitility.Awaitility.await().during(java.time.Duration.ofMillis(300)).atMost(java.time.Duration.ofSeconds(2)).until(() -> !failed.isDone());
            release.countDown(); replay.get(10, TimeUnit.SECONDS); failed.get(10, TimeUnit.SECONDS);
            var row = db.queryForMap("SELECT status, failure_count FROM dead_letter WHERE dead_letter_id=?", id);
            assertThat(row.get("status")).isEqualTo("OPEN");
            assertThat(((Number) row.get("failure_count")).intValue()).isEqualTo(2);
        } finally { release.countDown(); executor.shutdownNow(); }
    }

    @Test void monitorReportsStoredPendingAndBrokerBacklog() throws Exception {
        for (String status : java.util.List.of("OPEN", "PROPOSED", "PARKED", "REPLAYED")) {
            var event = event(); byte[] payload = body(event); store.ingest(QUEUE, AssignmentRabbitConfiguration.KEY, payload, headers(), event);
            db.update("UPDATE dead_letter SET status=? WHERE event_id=?", status, event.eventId().toString());
        }
        rabbit.send(AssignmentRabbitConfiguration.DLX, AssignmentRabbitConfiguration.KEY, new Message(new byte[]{1}, new MessageProperties()));
        var logger = (ch.qos.logback.classic.Logger) org.slf4j.LoggerFactory.getLogger(com.agricontract.inspection.infrastructure.messaging.DlqMonitor.class);
        var logs = new ch.qos.logback.core.read.ListAppender<ch.qos.logback.classic.spi.ILoggingEvent>(); logs.start(); logger.addAppender(logs);
        try {
            var factory = (org.springframework.amqp.rabbit.connection.CachingConnectionFactory) rabbit.getConnectionFactory();
            new com.agricontract.inspection.infrastructure.messaging.DlqMonitor(factory.getRabbitConnectionFactory(),
                    AssignmentRabbitConfiguration.DLQS, 3000, db).checkDlqDepth();
            assertThat(logs.list).extracting(ch.qos.logback.classic.spi.ILoggingEvent::getFormattedMessage)
                    .contains("event=inspection_dead_letters_pending messageCount=2",
                            "event=inspection_dlq_nonempty queue=" + QUEUE + ".dlq messageCount=1");
        } finally { logger.detachAppender(logs); logs.stop(); }
    }

    @Test void apiReplayOfAnAlreadyProcessedEventIsSkippedByTheOriginalConsumer() throws Exception {
        String contract = UUID.randomUUID().toString(), milestone = UUID.randomUUID().toString();
        var event = new EventEnvelope(UUID.randomUUID(), AssignmentRabbitConfiguration.KEY, 1, Instant.now(),
                "contract-service", contract, UUID.randomUUID().toString(), null, null,
                Map.of("contractId", contract, "milestoneId", milestone, "reason", "DISPUTE_ROUTED",
                        "reportDueBusinessDays", 2, "initiatedByActorId", UUID.randomUUID().toString(),
                        "requestedAt", Instant.now().toString()));
        byte[] payload = body(event);
        db.update("INSERT INTO processed_event (consumer_name, event_id, event_type) VALUES (?, ?, ?)",
                "inspection.level1_5_requested", event.eventId().toString(), event.eventType());
        String id = insert(QUEUE, AssignmentRabbitConfiguration.KEY, payload);
        action(id, "replay", UUID.randomUUID().toString(), "OPERATOR", UUID.randomUUID().toString(), reason())
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REPLAYED"));
        var listener = listeners.getListenerContainers().stream()
                .map(c -> (org.springframework.amqp.rabbit.listener.AbstractMessageListenerContainer) c)
                .filter(c -> java.util.Arrays.asList(c.getQueueNames()).contains(QUEUE)).findFirst().orElseThrow();
        var finished = new CountDownLatch(1);
        var error = new java.util.concurrent.atomic.AtomicReference<Throwable>();
        doAnswer(call -> {
            try { return call.callRealMethod(); }
            catch (Throwable failure) { error.set(failure); throw failure; }
            finally { finished.countDown(); }
        }).when(assignmentHandler).requested(any());
        try {
            listener.start();
            assertThat(finished.await(15, TimeUnit.SECONDS)).isTrue();
            assertThat(error.get()).isNull();
            org.awaitility.Awaitility.await().atMost(java.time.Duration.ofSeconds(10)).untilAsserted(() ->
                    assertThat(admin.getQueueInfo(QUEUE).getMessageCount()).isZero());
            assertThat(db.queryForObject("SELECT COUNT(*) FROM level1_5_inspection_assignment WHERE contract_id=?", Integer.class, contract)).isZero();
            assertThat(db.queryForObject("SELECT COUNT(*) FROM processed_event WHERE event_id=?", Integer.class, event.eventId().toString())).isEqualTo(1);
            assertThat(admin.getQueueInfo(QUEUE + ".dlq").getMessageCount()).isZero();
        } finally { listener.stop(); }
    }

    @Test void confirmedReplayThatFailsAgainReturnsToTheSameStoredRecord() throws Exception {
        var event = event(); byte[] payload = body(event);
        String id = insert(QUEUE, AssignmentRabbitConfiguration.KEY, payload);
        var original = listeners.getListenerContainers().stream()
                .map(c -> (org.springframework.amqp.rabbit.listener.AbstractMessageListenerContainer) c)
                .filter(c -> java.util.Arrays.asList(c.getQueueNames()).contains(QUEUE)).findFirst().orElseThrow();
        var deadLetters = listeners.getListenerContainers().stream()
                .map(c -> (org.springframework.amqp.rabbit.listener.AbstractMessageListenerContainer) c)
                .filter(c -> java.util.Arrays.asList(c.getQueueNames()).contains(QUEUE + ".dlq")).findFirst().orElseThrow();
        try {
            original.start(); deadLetters.start();
            action(id, "replay", UUID.randomUUID().toString(), "OPERATOR", UUID.randomUUID().toString(), reason())
                    .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REPLAYED"));
            org.awaitility.Awaitility.await().atMost(java.time.Duration.ofSeconds(20)).untilAsserted(() -> {
                var row = db.queryForMap("SELECT status, failure_count, event_id, body FROM dead_letter WHERE dead_letter_id=?", id);
                assertThat(row.get("status")).isEqualTo("OPEN");
                assertThat(((Number) row.get("failure_count")).intValue()).isEqualTo(2);
                assertThat(row.get("event_id")).isEqualTo(event.eventId().toString());
                assertThat((byte[]) row.get("body")).isEqualTo(payload);
            });
            assertThat(db.queryForObject("SELECT COUNT(*) FROM dead_letter WHERE event_id=?", Integer.class, event.eventId().toString())).isEqualTo(1);
            assertThat(db.queryForObject("SELECT COUNT(*) FROM dead_letter_action WHERE dead_letter_id=? AND action_type='FAILED_AGAIN'", Integer.class, id)).isEqualTo(1);
        } finally { original.stop(); deadLetters.stop(); }
    }

    private EventEnvelope event() { return new EventEnvelope(UUID.randomUUID(), "inspection.test_event", 1, Instant.now(), "test-service", UUID.randomUUID().toString(), "test", null, null, Map.of()); }
    private byte[] body(EventEnvelope event) { return codec.toJson(event).getBytes(StandardCharsets.UTF_8); }
    private byte[] headers() throws Exception { var out = new ByteArrayOutputStream(); new ValueWriter(new DataOutputStream(out)).writeTable(Map.of("opaque", new byte[]{0, -1, 42})); return out.toByteArray(); }
    private String insert(String queue, String key, byte[] body) throws Exception {
        var event = codec.parse(body); store.ingest(queue, key, body, headers(), event);
        return db.queryForObject("SELECT dead_letter_id FROM dead_letter WHERE event_id=?", String.class, event.eventId().toString());
    }
    private Message staffEvent(String user, UUID id, String action) {
        var json = new com.fasterxml.jackson.databind.ObjectMapper(); var e = json.createObjectNode();
        e.put("eventId", id.toString()); e.put("eventType", "user.staff_account_changed"); e.put("eventVersion", 1);
        e.put("occurredAt", "2026-12-01T00:00:00Z"); e.put("producer", "user-service"); e.put("aggregateId", user);
        var p = e.putObject("payload"); p.put("userId", user); p.put("role", "OPERATOR"); p.put("action", action);
        p.put("actorUserId", UUID.randomUUID().toString()); p.put("reason", "staff account action"); p.put("occurredAt", "2026-12-01T00:00:00Z");
        return new Message(e.toString().getBytes(StandardCharsets.UTF_8), new MessageProperties());
    }
    private String reason() { return "{\"reason\":\"" + REASON + "\"}"; }
    private String decision(boolean approve) { return "{\"approve\":" + approve + ",\"reason\":\"" + REASON + "\"}"; }
    private org.springframework.test.web.servlet.ResultActions action(String id, String operation, String actor, String role, String key, String body) throws Exception {
        return mvc.perform(post(ROOT + "/" + id + "/" + operation).header("X-Gateway-Secret", "test-gateway-secret")
                .header("X-User-Id", actor).header("X-User-Role", role).header("Idempotency-Key", key).contentType(MediaType.APPLICATION_JSON).content(body));
    }
}
