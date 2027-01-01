package com.agricontract.reputation.infrastructure;

import com.agricontract.reputation.application.dto.Detection;
import com.agricontract.reputation.application.dto.PairId;
import com.agricontract.reputation.domain.model.CompletedContractFact;
import com.agricontract.reputation.domain.model.DisputeOutcomeFact;
import com.agricontract.reputation.infrastructure.contract.FrozenSchemas;
import static com.agricontract.reputation.infrastructure.config.ConsumerQueuesDeclaredAhead.*;
import com.agricontract.reputation.infrastructure.messaging.ReputationFactConsumerTest;
import com.agricontract.reputation.infrastructure.persistence.JdbcFactRepository;
import com.agricontract.reputation.infrastructure.persistence.JdbcPairRiskStore;
import com.agricontract.reputation.infrastructure.messaging.DlqMonitor;
import com.agricontract.reputation.infrastructure.persistence.RemedyDeliveryReceipt;
import com.agricontract.reputation.infrastructure.persistence.JdbcRemedyDecisionLedger;
import com.agricontract.reputation.infrastructure.messaging.OutboxLockEventPublisher;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.UUID;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.util.AopTestUtils;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import static org.assertj.core.api.Assertions.*;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@SpringBootTest
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ReputationRabbitMySqlTest {
    static final String COMPLETED = "reputation-svc.contract.settled";
    static final String DISPUTE = "reputation-svc.milestone.dispute_resolved";
    static final String REMEDY = "reputation-svc.remedy.finalized";
    static final String STRUCTURING = "reputation-svc.analytics.structuring_pattern_detected";
    static final String STAFF = "reputation-svc.user.staff_account_changed";
    static final String STAFF_CHANGED = "user.staff_account_changed";
    static final String BROKER_USER = "reputation_test";
    static final String BROKER_PASSWORD = "test-only-broker-password";
    static final GenericContainer<?> RABBIT = new GenericContainer<>("rabbitmq:3.13.7-management")
            .withExposedPorts(5672, 15672)
            .withEnv("RABBITMQ_DEFAULT_USER", BROKER_USER)
            .withEnv("RABBITMQ_DEFAULT_PASS", BROKER_PASSWORD)
            .withEnv("RABBITMQ_SERVER_ADDITIONAL_ERL_ARGS", "-rabbit collect_statistics_interval 100")
            .waitingFor(Wait.forHttp("/api/overview").forPort(15672)
                    .withBasicCredentials(BROKER_USER, BROKER_PASSWORD));
    static { RABBIT.start(); }
    @DynamicPropertySource static void properties(DynamicPropertyRegistry r) {
        ReputationDatabaseFixture.properties(r);
        r.add("spring.rabbitmq.host", RABBIT::getHost);
        r.add("spring.rabbitmq.port", () -> RABBIT.getMappedPort(5672));
        r.add("spring.rabbitmq.username", () -> BROKER_USER);
        r.add("spring.rabbitmq.password", () -> BROKER_PASSWORD);
        r.add("spring.rabbitmq.listener.simple.concurrency", () -> 2);
        r.add("gateway.internal-secret", () -> "test-only-broker-gateway-secret");
        r.add("reputation.dead-letter-ingestion.enabled", () -> "false");
    }
    @Autowired RabbitTemplate rabbit;
    @Autowired AmqpAdmin brokerAdmin;
    @Autowired JdbcTemplate runtime;
    @Autowired ObjectMapper json;
    @Autowired DlqMonitor monitor;
    @Autowired @org.springframework.beans.factory.annotation.Qualifier("deadLetterIntakeContainer")
    org.springframework.amqp.rabbit.listener.SimpleMessageListenerContainer deadLetterIntake;
    @SpyBean(proxyTargetAware = true) JdbcFactRepository facts;
    @SpyBean(proxyTargetAware = true) RemedyDeliveryReceipt remedyReceipts;
    @SpyBean(proxyTargetAware = true) JdbcRemedyDecisionLedger decisionLedger;
    @SpyBean(proxyTargetAware = true) OutboxLockEventPublisher lockPublisher;
    @SpyBean(proxyTargetAware = true) JdbcPairRiskStore pairStore;
    @SpyBean(proxyTargetAware = true) com.agricontract.reputation.infrastructure.persistence.JdbcGovernanceActionStore governanceStore;
    final HttpClient management = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    @BeforeEach void resetFixtures() {
        deadLetterIntake.stop();
        ReputationDatabaseFixture.ADMIN.update("DELETE FROM dead_letter_action");
        ReputationDatabaseFixture.ADMIN.update("DELETE FROM dead_letter");
        reset(facts, remedyReceipts, lockPublisher, pairStore, governanceStore);
        brokerAdmin.purgeQueue(AUDIT_QUEUE, false);
        brokerAdmin.purgeQueue(AUDIT_DLQ, false);
        for (String queue : List.of(COMPLETED, DISPUTE, REMEDY, STRUCTURING, STAFF)) {
            brokerAdmin.purgeQueue(queue, false);
            brokerAdmin.purgeQueue(queue + ".dlq", false);
        }
        ReputationDatabaseFixture.ADMIN.update("DELETE FROM completed_contract_fact");
        ReputationDatabaseFixture.ADMIN.update("DELETE FROM dispute_outcome_fact");
        for (String table : List.of("governance_staff_event_receipt", "governance_proposer_mutex", "governance_decision_command", "governance_action_request", "pair_risk_detection_receipt", "pair_risk_state",
                "remedy_delivery_fingerprint", "processed_event", "lock_event_receipt", "event_outbox",
                "user_lock_state", "lock_override_event", "remedy_event_identity", "remedy_lock_evidence", "lock_entry")) {
            ReputationDatabaseFixture.ADMIN.update("DELETE FROM " + table);
        }
    }


    @Autowired com.agricontract.reputation.application.usecase.ManageGovernanceActions governance;
    @Autowired com.agricontract.reputation.application.usecase.ManagePairRisk risk;

    @Test void staffLockCancelsReplayProposalOnceThroughExistingConsumer() {
        UUID eventId = UUID.randomUUID(), userId = UUID.randomUUID(), letterId = UUID.randomUUID();
        ReputationDatabaseFixture.ADMIN.update("INSERT INTO dead_letter (dead_letter_id,queue,original_routing_key,event_id,body,properties,status,failure_count,first_failed_at,last_failed_at,proposed_by,proposed_at) VALUES (?,?,?,? ,?, '{}','PROPOSED',1,UTC_TIMESTAMP(3),UTC_TIMESTAMP(3),?,UTC_TIMESTAMP(3))",
                letterId.toString(), STAFF, STAFF_CHANGED, UUID.randomUUID().toString(), new byte[]{1}, userId.toString());
        var event = json.createObjectNode();
        event.put("eventId", eventId.toString()); event.put("eventType", STAFF_CHANGED);
        event.put("eventVersion", 1); event.put("occurredAt", "2026-12-01T00:00:00Z");
        event.put("producer", "user-service"); event.put("aggregateId", userId.toString());
        var subject = event.putObject("subject"); subject.put("type", "USER"); subject.put("id", userId.toString());
        var payload = event.putObject("payload"); payload.put("userId", userId.toString()); payload.put("role", "OPERATOR");
        payload.put("action", "LOCKED"); payload.put("actorUserId", UUID.randomUUID().toString());
        payload.put("reason", "locked"); payload.put("occurredAt", "2026-12-01T00:00:00Z");
        rabbit.send("agricontract.user", STAFF_CHANGED, ReputationFactConsumerTest.message(event));
        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> assertThat(runtime.queryForObject(
                "SELECT status FROM dead_letter WHERE dead_letter_id=?", String.class, letterId.toString())).isEqualTo("OPEN"));
        rabbit.send("agricontract.user", STAFF_CHANGED, ReputationFactConsumerTest.message(event));
        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> assertThat(runtime.queryForObject(
                "SELECT COUNT(*) FROM governance_staff_event_receipt WHERE event_id=?", Integer.class, eventId.toString())).isEqualTo(1));
        assertThat(runtime.queryForObject("SELECT COUNT(*) FROM dead_letter_action WHERE dead_letter_id=? AND action='CANCELLED'",
                Integer.class, letterId.toString())).isEqualTo(1);
    }

    @Test void staffEventRetriesAndDeadLettersOnItsOwnQueue() {
        UUID eventId = UUID.randomUUID(), userId = UUID.randomUUID();
        var e = json.createObjectNode();
        e.put("eventId", eventId.toString()); e.put("eventType", "user.staff_account_changed");
        e.put("eventVersion", 1); e.put("occurredAt", "2026-12-01T00:00:00Z");
        e.put("producer", "user-service"); e.put("aggregateId", userId.toString());
        var subject = e.putObject("subject"); subject.put("type", "USER"); subject.put("id", userId.toString());
        var p = e.putObject("payload"); p.put("userId", userId.toString()); p.put("role", "OPERATOR");
        p.put("action", "LOCKED"); p.put("actorUserId", UUID.randomUUID().toString());
        p.put("reason", "locked"); p.put("occurredAt", "2026-12-01T00:00:00Z");
        doThrow(new DataAccessResourceFailureException("temporary")).doCallRealMethod().when(governanceStore).claimStaffEvent(eventId);
        rabbit.send("agricontract.user", "user.staff_account_changed", ReputationFactConsumerTest.message(e));
        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> assertThat(runtime.queryForObject(
                "SELECT COUNT(*) FROM governance_staff_event_receipt WHERE event_id=?", Integer.class, eventId.toString())).isEqualTo(1));
        verify(governanceStore, atLeast(2)).claimStaffEvent(eventId);
        UUID failed = UUID.randomUUID(); e.put("eventId", failed.toString());
        doThrow(new DataAccessResourceFailureException("unavailable")).when(governanceStore).claimStaffEvent(failed);
        rabbit.send("agricontract.user", "user.staff_account_changed", ReputationFactConsumerTest.message(e));
        assertThat(rabbit.receive(STAFF + ".dlq", 20000)).isNotNull();
        verify(governanceStore, times(3)).claimStaffEvent(failed);
    }

    @Test void governanceOutboxRoutesToDurableDeclaredAheadAuditQueueWithoutConsumer() throws Exception {
        var pair = new com.agricontract.reputation.application.dto.PairId(UUID.randomUUID(), UUID.randomUUID());
        UUID action = UUID.randomUUID(), key = UUID.randomUUID();
        var maker = new com.agricontract.reputation.application.usecase.ManageGovernanceActions.Actor(UUID.randomUUID(), List.of("OPERATOR"));
        var checker = new com.agricontract.reputation.application.usecase.ManageGovernanceActions.Actor(UUID.randomUUID(), List.of("ARBITRATOR"));
        risk.detect(new com.agricontract.reputation.application.dto.Detection(UUID.randomUUID(), pair, java.time.Instant.now(), 5));
        governance.proposeClear(maker, action, pair.buyerId(), pair.sellerId(), "reviewed");
        governance.approve(checker, action, key, "yes");
        governance.approve(checker, action, key, "yes");
        var factory = new org.springframework.amqp.rabbit.connection.CachingConnectionFactory(RABBIT.getHost(), RABBIT.getMappedPort(5672));
        factory.setUsername(BROKER_USER);
        factory.setPassword(BROKER_PASSWORD);
        factory.setPublisherConfirmType(org.springframework.amqp.rabbit.connection.CachingConnectionFactory.ConfirmType.CORRELATED);
        factory.setPublisherReturns(true);
        var sender = new RabbitTemplate(factory);
        sender.setMandatory(true);
        sender.setReturnsCallback(returned -> {});
        var poller = new com.agricontract.eventing.outbox.OutboxPoller(runtime, sender,
                new org.springframework.transaction.support.TransactionTemplate(
                        new org.springframework.jdbc.datasource.DataSourceTransactionManager(runtime.getDataSource())),
                "agricontract.reputation", 20, Duration.ofSeconds(5));
        String queueName = "test.governance." + UUID.randomUUID();
        var queue = new org.springframework.amqp.core.Queue(queueName, false, false, false);
        try {
            // Only Reputation is running. Audit's durable backlog must exist before its ingestion rollout.
            var main = queueStats(AUDIT_QUEUE);
            assertThat(main.path("durable").asBoolean()).isTrue();
            assertThat(main.path("auto_delete").asBoolean()).isFalse();
            assertThat(main.path("exclusive").asBoolean()).isFalse();
            assertThat(main.path("consumers").asInt()).isZero();
            assertThat(main.path("arguments")).isEqualTo(json.valueToTree(java.util.Map.of("x-dead-letter-exchange", AUDIT_DLX)));
            var dead = queueStats(AUDIT_DLQ);
            assertThat(dead.path("durable").asBoolean()).isTrue();
            assertThat(dead.path("auto_delete").asBoolean()).isFalse();
            assertThat(dead.path("exclusive").asBoolean()).isFalse();
            assertThat(dead.path("arguments").size()).isZero();
            assertThat(managementGet("/api/exchanges/%2F/" + AUDIT_DLX).path("type").asText()).isEqualTo("direct");
            assertThat(managementGet("/api/exchanges/%2F/" + REPUTATION_EXCHANGE + "/bindings/source"))
                    .anySatisfy(binding -> {
                        assertThat(binding.path("destination").asText()).isEqualTo(AUDIT_QUEUE);
                        assertThat(binding.path("routing_key").asText()).isEqualTo(GOVERNANCE_RECORDED);
                    });
            assertThat(managementGet("/api/exchanges/%2F/" + AUDIT_DLX + "/bindings/source"))
                    .anySatisfy(binding -> {
                        assertThat(binding.path("destination").asText()).isEqualTo(AUDIT_DLQ);
                        assertThat(binding.path("routing_key").asText()).isEqualTo(GOVERNANCE_RECORDED);
                    });
            // Restart-style re-declaration and an independent Audit-convention declaration must both be no-ops.
            ((org.springframework.amqp.rabbit.core.RabbitAdmin) brokerAdmin).initialize();
            ((org.springframework.amqp.rabbit.core.RabbitAdmin) brokerAdmin).initialize();
            var auditAdmin = new org.springframework.amqp.rabbit.core.RabbitAdmin(factory);
            auditAdmin.declareQueue(org.springframework.amqp.core.QueueBuilder.durable(AUDIT_QUEUE).deadLetterExchange(AUDIT_DLX).build());
            auditAdmin.declareQueue(org.springframework.amqp.core.QueueBuilder.durable(AUDIT_DLQ).build());
            // Existing clearance consumer stand-in, without an Audit consumer for governance.
            brokerAdmin.declareQueue(queue);
            var exchange = new org.springframework.amqp.core.TopicExchange(REPUTATION_EXCHANGE);
            brokerAdmin.declareBinding(org.springframework.amqp.core.BindingBuilder.bind(queue).to(exchange).with("reputation.elevated_risk_cleared"));
            poller.poll();
            poller.poll();
            assertThat(runtime.queryForList("SELECT status FROM event_outbox", String.class)).hasSize(3).containsOnly("PUBLISHED");
            assertThat(runtime.queryForList("SELECT attempts FROM event_outbox ORDER BY id", Integer.class)).containsExactly(0, 0, 0);
            assertThat(brokerAdmin.getQueueInfo(AUDIT_QUEUE).getMessageCount()).isEqualTo(2);
            assertThat(queueStats(AUDIT_QUEUE).path("consumers").asInt()).isZero();
            var clearance = rabbit.receive(queueName, 5000);
            assertThat(clearance).isNotNull();
            FrozenSchemas.assertEvent("reputationElevatedRiskCleared", json.readTree(clearance.getBody()));
            assertThat(json.readTree(clearance.getBody()).path("payload").path("clearReason").asText()).isEqualTo("GOVERNANCE_APPROVED");
            assertThat(rabbit.receive(queueName, 200)).isNull();
            // A manual basic.get/reject verifies Audit DLX routing while no listener consumes its queue.
            byte[] proposed = rabbit.execute(channel -> {
                var message = channel.basicGet(AUDIT_QUEUE, false);
                assertThat(message).isNotNull();
                channel.basicReject(message.getEnvelope().getDeliveryTag(), false);
                return message.getBody();
            });
            var event = json.readTree(proposed);
            FrozenSchemas.assertEvent("reputationGovernanceActionRecorded", event);
            assertThat(event.path("payload").path("stage").asText()).isEqualTo("PROPOSED");
            var rejected = rabbit.receive(AUDIT_DLQ, 5000);
            assertThat(rejected).isNotNull();
            assertThat(rejected.getBody()).isEqualTo(proposed);
            assertThat(rejected.getMessageProperties().getReceivedExchange()).isEqualTo(AUDIT_DLX);
            assertThat(rejected.getMessageProperties().getReceivedRoutingKey()).isEqualTo(GOVERNANCE_RECORDED);
            assertThat(rejected.getMessageProperties().getXDeathHeader().getFirst().get("queue")).isEqualTo(AUDIT_QUEUE);
            assertThat(rejected.getMessageProperties().getXDeathHeader().getFirst().get("reason")).isEqualTo("rejected");
            var approved = rabbit.receive(AUDIT_QUEUE, 5000);
            assertThat(approved).isNotNull();
            var approvedEvent = json.readTree(approved.getBody());
            FrozenSchemas.assertEvent("reputationGovernanceActionRecorded", approvedEvent);
            assertThat(approvedEvent.path("payload").path("stage").asText()).isEqualTo("APPROVED");
            assertThat(rabbit.receive(AUDIT_QUEUE, 200)).isNull();
        } finally {
            brokerAdmin.deleteQueue(queueName);
            factory.destroy();
            ReputationDatabaseFixture.ADMIN.update("DELETE FROM governance_decision_command");
            ReputationDatabaseFixture.ADMIN.update("DELETE FROM governance_action_request");
        }
    }

    @Test void structuringCommitsBeforeAckAndTransientDatabaseFailureIsRetried() throws Exception {
        var event = structuring();
        FrozenSchemas.assertEvent("analyticsStructuringPatternDetected", event);
        var write = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var attempts = new AtomicInteger();
        doAnswer(call -> {
            call.callRealMethod();
            if (attempts.incrementAndGet() == 1) {
                write.countDown();
                requireSignal(release);
                throw new DataAccessResourceFailureException("simulated write failure");
            }
            return null;
        }).when(AopTestUtils.<JdbcPairRiskStore>getUltimateTargetObject(pairStore)).elevate(any(), any());

        long before = acknowledgments(STRUCTURING);
        try {
            publishStructuring(event);
            requireSignal(write);
            awaitUnacknowledged(STRUCTURING);
            assertThat(acknowledgments(STRUCTURING)).isEqualTo(before);
            assertThat(count("pair_risk_detection_receipt")).isZero();
            assertThat(count("pair_risk_state")).isZero();
        } finally {
            release.countDown();
        }
        awaitAcknowledgments(STRUCTURING, before + 1);
        publishStructuring(event);
        awaitAcknowledgments(STRUCTURING, before + 2);
        assertThat(attempts).hasValue(2);
        assertThat(count("pair_risk_detection_receipt")).isEqualTo(1);
        assertThat(count("pair_risk_state")).isEqualTo(1);
        assertThat(runtime.queryForObject("SELECT contract_count FROM pair_risk_state", Integer.class)).isEqualTo(5);
        assertThat(count("lock_entry")).isZero();
        assertThat(count("event_outbox")).isZero();
    }

    @Test void structuringInvalidAndExhaustedDatabaseDeliveriesGoToTheRestrictedDlq() throws Exception {
        var invalid = structuring();
        ((ObjectNode) invalid.path("payload")).put("nearThresholdCount", "5");
        publishStructuring(invalid);
        assertDeadLetter(STRUCTURING, invalid);
        verifyNoInteractions(AopTestUtils.<JdbcPairRiskStore>getUltimateTargetObject(pairStore));

        var valid = structuring();
        var target = AopTestUtils.<JdbcPairRiskStore>getUltimateTargetObject(pairStore);
        doThrow(new DataAccessResourceFailureException("simulated database failure")).when(target).elevate(any(), any());
        publishStructuring(valid);
        assertDeadLetter(STRUCTURING, valid);
        verify(target, times(3)).elevate(any(), any());
        assertThat(count("pair_risk_detection_receipt")).isZero();
        assertThat(count("pair_risk_state")).isZero();

        reset(target);
        long before = acknowledgments(STRUCTURING);
        publishStructuring(valid);
        awaitAcknowledgments(STRUCTURING, before + 1);
        assertThat(count("pair_risk_detection_receipt")).isEqualTo(1);
        assertThat(count("pair_risk_state")).isEqualTo(1);
    }

    private ObjectNode structuring() {
        var event = json.createObjectNode();
        event.put("eventId", UUID.randomUUID().toString());
        event.put("eventType", "analytics.structuring_pattern_detected");
        event.put("producer", "analytics-service");
        event.put("aggregateId", UUID.randomUUID().toString());
        event.put("eventVersion", 1);
        event.put("occurredAt", "2025-03-01T00:00:00Z");
        var payload = event.putObject("payload");
        payload.put("buyerId", UUID.randomUUID().toString());
        payload.put("sellerId", UUID.randomUUID().toString());
        var contracts = payload.putArray("contractIds");
        for (int i = 0; i < 5; i++) contracts.add(UUID.randomUUID().toString());
        payload.put("nearThresholdCount", 5);
        payload.put("windowStart", "2024-12-01T00:00:00Z");
        payload.put("windowEnd", "2025-03-01T00:00:00Z");
        payload.put("detectedAt", "2025-03-01T00:00:00Z");
        return event;
    }

    private void publishStructuring(ObjectNode event) {
        rabbit.send("agricontract.analytics", event.path("eventType").asText(), ReputationFactConsumerTest.message(event));
    }

    ObjectNode remedy(String role, boolean eligible, String reason, java.time.Instant decided) {
        ObjectNode event = ReputationFactConsumerTest.event("contract.settled");
        event.put("eventType", "remedy.finalized");
        event.put("occurredAt", decided.toString());
        ObjectNode p = (ObjectNode) event.get("payload");
        p.removeAll();
        p.put("remedyDecisionId", java.util.UUID.randomUUID().toString());
        p.put("attributionDecisionId", java.util.UUID.randomUUID().toString());
        p.putNull("breachCaseId");
        p.put("contractId", event.get("aggregateId").asText());
        p.put("buyerId", java.util.UUID.randomUUID().toString());
        p.put("sellerId", java.util.UUID.randomUUID().toString());
        p.putArray("affectedMilestoneIds");
        p.put("settledMilestoneCount", 0);
        if (role == null) p.putNull("finalBreachingRole"); else p.put("finalBreachingRole", role);
        if (reason == null) p.putNull("breachReasonCode"); else p.put("breachReasonCode", reason);
        p.putNull("qualityDisposition");
        p.put("decisionSource", "SYSTEM");
        p.put("penaltyEligible", false);
        p.put("reputationEligible", eligible);
        p.putArray("remedyLegs");
        return event;
    }

    @Test void remedyDeliveriesMapRolesAndDeduplicate() throws Exception {
        ObjectNode seller = remedy("SELLER", true, "SHORTFALL", java.time.Instant.now());
        ObjectNode buyer = remedy("BUYER", true, "FUNDING_FAILURE", java.time.Instant.now());
        FrozenSchemas.assertEvent("remedyFinalized", seller);
        FrozenSchemas.assertEvent("remedyFinalized", buyer);
        long before = acknowledgments(REMEDY);
        publish(seller); publish(buyer);
        awaitAcknowledgments(REMEDY, before + 2);
        publish(seller);
        var otherEvent = seller.deepCopy();
        otherEvent.put("eventId", java.util.UUID.randomUUID().toString());
        publish(otherEvent);
        awaitAcknowledgments(REMEDY, before + 4);
        assertThat(count("lock_entry")).isEqualTo(2);
        assertThat(count("processed_event")).isEqualTo(3);
        assertThat(count("event_outbox")).isEqualTo(2);
        assertThat(runtime.queryForObject("SELECT user_id FROM lock_entry WHERE remedy_decision_id=?", String.class,
                seller.path("payload").path("remedyDecisionId").asText())).isEqualTo(seller.path("payload").path("sellerId").asText());
        assertThat(runtime.queryForObject("SELECT user_id FROM lock_entry WHERE remedy_decision_id=?", String.class,
                buyer.path("payload").path("remedyDecisionId").asText())).isEqualTo(buyer.path("payload").path("buyerId").asText());
        for (String envelope : runtime.queryForList("SELECT envelope FROM event_outbox", String.class)) {
            FrozenSchemas.assertEvent("reputationLocked", json.readTree(envelope));
        }
    }

    @Test void noFaultAndIneligibleDeliveriesAreRecordedWithoutLocks() throws Exception {
        var noFault = remedy(null, false, null, java.time.Instant.now());
        var ineligible = remedy("SELLER", false, "PRODUCTION_SHOCK_NON_FM", java.time.Instant.now());
        FrozenSchemas.assertEvent("remedyFinalized", noFault);
        FrozenSchemas.assertEvent("remedyFinalized", ineligible);
        long before = acknowledgments(REMEDY);
        publish(noFault); publish(ineligible);
        awaitAcknowledgments(REMEDY, before + 2);
        publish(noFault);
        awaitAcknowledgments(REMEDY, before + 3);
        var matching = noFault.deepCopy();
        matching.put("eventId", java.util.UUID.randomUUID().toString());
        matching.put("correlationId", java.util.UUID.randomUUID().toString());
        var matchingPayload = (ObjectNode) matching.get("payload");
        matchingPayload.set("contractId", matchingPayload.remove("contractId"));
        publish(matching);
        awaitAcknowledgments(REMEDY, before + 4);
        assertThat(count("processed_event")).isEqualTo(3);
        assertThat(count("remedy_event_identity")).isEqualTo(3);
        assertThat(count("remedy_lock_evidence")).isEqualTo(2);
        assertThat(count("lock_entry")).isZero();
        assertThat(count("event_outbox")).isZero();
    }

    @Test void concurrentDuplicateDeliveriesProduceOneLockAndOneOutboxEvent() throws Exception {
        var event = remedy("SELLER", true, "SHORTFALL", java.time.Instant.now());
        long before = acknowledgments(REMEDY);
        publish(event);
        publish(event);
        awaitAcknowledgments(REMEDY, before + 2);
        assertThat(count("processed_event")).isEqualTo(1);
        assertThat(count("lock_entry")).isEqualTo(1);
        assertThat(count("user_lock_state")).isEqualTo(1);
        assertThat(count("event_outbox")).isEqualTo(1);
    }

    @Test void oversizedMilestoneCountIsRejectedWithoutTruncation() throws Exception {
        var event = remedy("SELLER", true, "SHORTFALL", java.time.Instant.now());
        ((ObjectNode) event.get("payload")).put("settledMilestoneCount", 2147483648L);
        FrozenSchemas.assertEvent("remedyFinalized", event);
        publish(event);
        assertDeadLetter(REMEDY, event);
        assertThat(count("processed_event")).isZero();
        assertThat(count("remedy_lock_evidence")).isZero();
        assertThat(count("lock_entry")).isZero();
    }

    @Test void maximumMilestoneCountIsAccepted() throws Exception {
        var event = remedy("SELLER", true, "SHORTFALL", java.time.Instant.now());
        ((ObjectNode) event.get("payload")).put("settledMilestoneCount", Integer.MAX_VALUE);
        long before = acknowledgments(REMEDY);
        publish(event);
        awaitAcknowledgments(REMEDY, before + 1);
        assertThat(runtime.queryForObject("SELECT settled_milestone_count FROM remedy_lock_evidence", Integer.class))
                .isEqualTo(Integer.MAX_VALUE);
        assertThat(count("lock_entry")).isEqualTo(1);
    }
    @Test void remedyDeliveryIsUnacknowledgedUntilTransactionCommits() throws Exception {
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        doAnswer(call -> {
            Object result = call.callRealMethod();
            entered.countDown();
            requireSignal(release);
            return result;
        }).when(AopTestUtils.<RemedyDeliveryReceipt>getUltimateTargetObject(remedyReceipts)).claim(any(), any());
        var event = remedy("SELLER", true, "SHORTFALL", java.time.Instant.now());
        long before = acknowledgments(REMEDY);
        try {
            publish(event);
            requireSignal(entered);
            awaitUnacknowledged(REMEDY);
            assertThat(count("processed_event")).isZero();
            assertThat(count("lock_entry")).isZero();
        } finally {
            release.countDown();
        }
        awaitAcknowledgments(REMEDY, before + 1);
        assertThat(count("processed_event")).isEqualTo(1);
        assertThat(count("lock_entry")).isEqualTo(1);
    }

    @Test void ineligibleDecisionCannotBeReplayedAsEligible() throws Exception {
        var first = remedy("SELLER", false, "SHORTFALL", java.time.Instant.now());
        FrozenSchemas.assertEvent("remedyFinalized", first);
        long before = acknowledgments(REMEDY);
        publish(first);
        awaitAcknowledgments(REMEDY, before + 1);
        var conflict = first.deepCopy();
        conflict.put("eventId", java.util.UUID.randomUUID().toString());
        ((ObjectNode) conflict.get("payload")).put("reputationEligible", true);
        FrozenSchemas.assertEvent("remedyFinalized", conflict);
        publish(conflict);
        assertDeadLetter(REMEDY, conflict);
        assertThat(count("lock_entry")).isZero();
        assertThat(count("event_outbox")).isZero();
        assertThat(count("remedy_lock_evidence")).isEqualTo(1);
        assertThat(count("remedy_event_identity")).isEqualTo(1);
        assertThat(count("user_lock_state")).isZero();
    }

    @Test void decisionConflictsAreRejectedAndFollowingDeliveriesSucceed() throws Exception {
        List<java.util.function.Consumer<ObjectNode>> mutations = List.of(
                p -> p.put("reputationEligible", false),
                p -> p.put("attributionDecisionId", java.util.UUID.randomUUID().toString()),
                p -> p.put("finalBreachingRole", "BUYER"),
                p -> p.put("buyerId", java.util.UUID.randomUUID().toString()),
                p -> p.put("sellerId", java.util.UUID.randomUUID().toString()),
                p -> p.put("breachReasonCode", "NON_DELIVERY"),
                p -> p.put("settledMilestoneCount", 1),
                p -> p.put("contractId", java.util.UUID.randomUUID().toString()),
                p -> p.put("decisionSource", "ARBITRATOR"),
                p -> p.put("breachCaseId", java.util.UUID.randomUUID().toString()),
                p -> p.put("penaltyEligible", true),
                p -> p.putArray("affectedMilestoneIds").add(java.util.UUID.randomUUID().toString()),
                p -> {
                    var leg = p.putArray("remedyLegs").addObject();
                    leg.put("remedyLegId", java.util.UUID.randomUUID().toString());
                    leg.put("remedyType", "NONE");
                    leg.put("fundType", "BUYER_DEPOSIT");
                    leg.put("role", "BUYER");
                    leg.put("amount", "1.00");
                });
        int expected = 0;
        for (var mutate : mutations) {
            var first = remedy("SELLER", true, "SHORTFALL", java.time.Instant.now());
            var conflict = first.deepCopy();
            conflict.put("eventId", java.util.UUID.randomUUID().toString());
            mutate.accept((ObjectNode) conflict.get("payload"));
            FrozenSchemas.assertEvent("remedyFinalized", first);
            FrozenSchemas.assertEvent("remedyFinalized", conflict);
            long before = acknowledgments(REMEDY);
            publish(first);
            awaitAcknowledgments(REMEDY, before + 1);
            publish(conflict);
            assertDeadLetter(REMEDY, conflict);
            expected++;
            assertThat(count("lock_entry")).isEqualTo(expected);
            assertThat(count("processed_event")).isEqualTo(expected);
            assertThat(count("remedy_lock_evidence")).isEqualTo(expected);
        }
        var after = remedy(null, false, null, java.time.Instant.now());
        long before = acknowledgments(REMEDY);
        publish(after);
        awaitAcknowledgments(REMEDY, before + 1);
        assertThat(count("remedy_lock_evidence")).isEqualTo(expected + 1);
        assertThat(count("lock_entry")).isEqualTo(expected);
    }

    @Test void sameDecisionWithDifferentDecisionTimeConflicts() throws Exception {
        var first = remedy("SELLER", true, "SHORTFALL", java.time.Instant.now());
        long before = acknowledgments(REMEDY);
        publish(first);
        awaitAcknowledgments(REMEDY, before + 1);
        var conflict = first.deepCopy();
        conflict.put("eventId", java.util.UUID.randomUUID().toString());
        conflict.put("occurredAt", java.time.Instant.parse(first.get("occurredAt").asText()).plusSeconds(1).toString());
        FrozenSchemas.assertEvent("remedyFinalized", conflict);
        publish(conflict);
        assertDeadLetter(REMEDY, conflict);
        assertThat(count("lock_entry")).isEqualTo(1);
        assertThat(count("processed_event")).isEqualTo(1);
        assertThat(count("remedy_lock_evidence")).isEqualTo(1);
    }

    @Test void changedQualityDispositionConflictsForValidPayloads() throws Exception {
        var first = remedy("SELLER", true, "QUALITY_BELOW_COMMITTED", java.time.Instant.now());
        ((ObjectNode) first.get("payload")).put("penaltyEligible", true);
        var conflict = first.deepCopy();
        conflict.put("eventId", java.util.UUID.randomUUID().toString());
        ((ObjectNode) conflict.get("payload")).put("qualityDisposition", "NON_CONFORMING");
        FrozenSchemas.assertEvent("remedyFinalized", first);
        FrozenSchemas.assertEvent("remedyFinalized", conflict);
        long before = acknowledgments(REMEDY);
        publish(first);
        awaitAcknowledgments(REMEDY, before + 1);
        publish(conflict);
        assertDeadLetter(REMEDY, conflict);
        assertThat(count("lock_entry")).isEqualTo(1);
    }

    @Test void expiredDecisionStillRejectsConflictingReplay() throws Exception {
        var first = remedy("SELLER", true, "SHORTFALL", java.time.Instant.parse("2020-01-01T00:00:00Z"));
        long before = acknowledgments(REMEDY);
        publish(first);
        awaitAcknowledgments(REMEDY, before + 1);
        var conflict = first.deepCopy();
        conflict.put("eventId", java.util.UUID.randomUUID().toString());
        ((ObjectNode) conflict.get("payload")).put("reputationEligible", false);
        FrozenSchemas.assertEvent("remedyFinalized", conflict);
        publish(conflict);
        assertDeadLetter(REMEDY, conflict);
        assertThat(count("remedy_lock_evidence")).isEqualTo(1);
        assertThat(count("lock_entry")).isEqualTo(1);
        assertThat(count("user_lock_state")).isZero();
        assertThat(count("event_outbox")).isZero();
    }

    @Test void concurrentEligibleAndIneligibleDecisionsHaveOneWinner() throws Exception {
        var entered = new CountDownLatch(2);
        var release = new CountDownLatch(1);
        doAnswer(call -> {
            entered.countDown();
            requireSignal(release);
            return call.callRealMethod();
        }).when(AopTestUtils.<JdbcRemedyDecisionLedger>getUltimateTargetObject(decisionLedger)).claim(any(), any());
        var first = remedy("SELLER", false, "SHORTFALL", java.time.Instant.now());
        var second = first.deepCopy();
        second.put("eventId", java.util.UUID.randomUUID().toString());
        ((ObjectNode) second.get("payload")).put("reputationEligible", true);
        FrozenSchemas.assertEvent("remedyFinalized", first);
        FrozenSchemas.assertEvent("remedyFinalized", second);
        long before = acknowledgments(REMEDY);
        try {
            publish(first);
            publish(second);
            assertThat(entered.await(10, TimeUnit.SECONDS)).isTrue();
        } finally {
            release.countDown();
        }
        Message dead = rabbit.receive(REMEDY + ".dlq", 15000);
        assertThat(dead).isNotNull();
        awaitAcknowledgments(REMEDY, before + 1);
        assertThat(count("remedy_lock_evidence")).isEqualTo(1);
        assertThat(count("processed_event")).isEqualTo(1);
        assertThat(count("remedy_event_identity")).isEqualTo(1);
        String winner = runtime.queryForObject("SELECT event_id FROM processed_event", String.class);
        int expectedLocks = winner.equals(second.get("eventId").asText()) ? 1 : 0;
        assertThat(count("lock_entry")).isEqualTo(expectedLocks);
        assertThat(count("user_lock_state")).isEqualTo(expectedLocks);
        assertThat(count("event_outbox")).isEqualTo(expectedLocks);
    }

    @Test void failureAfterDecisionEvidenceRollsBackAndCanRetry() throws Exception {
        var calls = new AtomicInteger();
        doAnswer(call -> {
            if (calls.get() == 1) {
                assertThat(ReputationDatabaseFixture.ADMIN.queryForObject("SELECT COUNT(*) FROM remedy_lock_evidence", Integer.class)).isZero();
                assertThat(ReputationDatabaseFixture.ADMIN.queryForObject("SELECT COUNT(*) FROM processed_event", Integer.class)).isZero();
            }
            Object result = call.callRealMethod();
            if (calls.incrementAndGet() == 1) throw new DataAccessResourceFailureException("injected after decision evidence");
            return result;
        }).when(AopTestUtils.<JdbcRemedyDecisionLedger>getUltimateTargetObject(decisionLedger)).claim(any(), any());
        var event = remedy(null, false, null, java.time.Instant.now());
        long before = acknowledgments(REMEDY);
        publish(event);
        awaitAcknowledgments(REMEDY, before + 1);
        assertThat(calls).hasValue(2);
        assertThat(count("remedy_lock_evidence")).isEqualTo(1);
        assertThat(count("processed_event")).isEqualTo(1);
        assertThat(count("remedy_event_identity")).isEqualTo(1);
        assertThat(count("lock_entry")).isZero();
        assertThat(count("user_lock_state")).isZero();
        assertThat(count("event_outbox")).isZero();
    }

    @Test void invalidAndConflictingRemediesReachDlqWithoutExtraEffects() throws Exception {
        var invalid = remedy("SELLER", true, null, java.time.Instant.now());
        publish(invalid);
        assertDeadLetter(REMEDY, invalid);
        assertThat(count("processed_event")).isZero();
        var missing = remedy("BUYER", true, "FUNDING_FAILURE", java.time.Instant.now());
        ((ObjectNode) missing.get("payload")).remove("settledMilestoneCount");
        publish(missing);
        assertDeadLetter(REMEDY, missing);
        var original = remedy("SELLER", true, "SHORTFALL", java.time.Instant.now());
        long before = acknowledgments(REMEDY);
        publish(original);
        awaitAcknowledgments(REMEDY, before + 1);
        var conflict = original.deepCopy();
        ((ObjectNode) conflict.get("payload")).put("sellerId", java.util.UUID.randomUUID().toString());
        publish(conflict);
        assertDeadLetter(REMEDY, conflict);
        var decisionConflict = conflict.deepCopy();
        decisionConflict.put("eventId", java.util.UUID.randomUUID().toString());
        publish(decisionConflict);
        assertDeadLetter(REMEDY, decisionConflict);
        assertThat(count("lock_entry")).isEqualTo(1);
        assertThat(count("processed_event")).isEqualTo(1);
    }

    @Test void invalidRemedyFieldsReachDlq() throws Exception {
        var badId = remedy("SELLER", true, "SHORTFALL", java.time.Instant.now());
        ((ObjectNode) badId.get("payload")).put("buyerId", "not-a-uuid");
        var negative = remedy("SELLER", true, "SHORTFALL", java.time.Instant.now());
        ((ObjectNode) negative.get("payload")).put("settledMilestoneCount", -1);
        var fractional = remedy("SELLER", true, "SHORTFALL", java.time.Instant.now());
        ((ObjectNode) fractional.get("payload")).put("settledMilestoneCount", new java.math.BigDecimal("1.00000000000000000001"));
        var nullCount = remedy("SELLER", true, "SHORTFALL", java.time.Instant.now());
        ((ObjectNode) nullCount.get("payload")).putNull("settledMilestoneCount");
        var textCount = remedy("SELLER", true, "SHORTFALL", java.time.Instant.now());
        ((ObjectNode) textCount.get("payload")).put("settledMilestoneCount", "1");
        var invalidQuality = remedy("BUYER", true, "FUNDING_FAILURE", java.time.Instant.now());
        ((ObjectNode) invalidQuality.get("payload")).put("qualityDisposition", "NON_CONFORMING");
        var wrongProducer = remedy("SELLER", true, "SHORTFALL", java.time.Instant.now());
        wrongProducer.put("producer", "user-service");
        for (var event : List.of(badId, negative, fractional, nullCount, textCount, invalidQuality, wrongProducer)) {
            publish(event);
            assertDeadLetter(REMEDY, event);
        }
        assertThat(count("processed_event")).isZero();
        assertThat(count("lock_entry")).isZero();
    }

    @Test void expiredRemedyOnlyRecordsHistoryAndReceipt() throws Exception {
        var expired = remedy("SELLER", true, "SHORTFALL", java.time.Instant.parse("1960-01-01T00:00:00Z"));
        long before = acknowledgments(REMEDY);
        publish(expired);
        awaitAcknowledgments(REMEDY, before + 1);
        assertThat(count("lock_entry")).isEqualTo(1);
        assertThat(count("processed_event")).isEqualTo(1);
        assertThat(count("user_lock_state")).isZero();
        assertThat(count("event_outbox")).isZero();
        assertThat(count("lock_event_receipt")).isZero();
    }

    @Test void lockExpiryAfter2038IsPersistedAndPublished() throws Exception {
        var event = remedy("SELLER", true, "SHORTFALL", java.time.Instant.parse("2040-01-01T00:00:00Z"));
        long before = acknowledgments(REMEDY);
        publish(event);
        awaitAcknowledgments(REMEDY, before + 1);
        assertThat(runtime.queryForObject("SELECT locked_until FROM lock_entry", java.time.LocalDateTime.class))
                .isEqualTo(java.time.LocalDateTime.parse("2040-01-04T00:00:00"));
        assertThat(runtime.queryForObject("SELECT effective_locked_until FROM user_lock_state", java.time.LocalDateTime.class))
                .isEqualTo(java.time.LocalDateTime.parse("2040-01-04T00:00:00"));
        assertThat(count("event_outbox")).isEqualTo(1);
    }

    @Test void receiptAndBusinessDataRollbackTogetherOnTransientFailure() throws Exception {
        var attempts = new AtomicInteger();
        doAnswer(call -> {
            Object result = call.callRealMethod();
            if (attempts.incrementAndGet() == 1) throw new DataAccessResourceFailureException("injected after receipt");
            return result;
        }).when(AopTestUtils.<RemedyDeliveryReceipt>getUltimateTargetObject(remedyReceipts)).claim(any(), any());
        var event = remedy("SELLER", true, "SHORTFALL", java.time.Instant.now());
        long before = acknowledgments(REMEDY);
        publish(event);
        awaitAcknowledgments(REMEDY, before + 1);
        assertThat(attempts).hasValue(2);
        assertThat(count("processed_event")).isEqualTo(1);
        assertThat(count("remedy_delivery_fingerprint")).isEqualTo(1);
        assertThat(count("lock_entry")).isEqualTo(1);
        assertThat(count("event_outbox")).isEqualTo(1);
    }

    @Test void outboxFailureRollsBackReceiptAndLedgerBeforeDlqReplay() throws Exception {
        doAnswer(call -> {
            call.callRealMethod();
            throw new DataAccessResourceFailureException("injected after outbox write");
        }).when(lockPublisher).publish(any(), anyBoolean(), any(), any(), anyLong(), any(), any(), any());
        var event = remedy("SELLER", true, "SHORTFALL", java.time.Instant.now());
        publish(event);
        Message dead = assertDeadLetter(REMEDY, event);
        for (String table : List.of("processed_event", "remedy_delivery_fingerprint", "lock_entry", "remedy_lock_evidence",
                "remedy_event_identity", "user_lock_state", "lock_event_receipt", "event_outbox")) {
            assertThat(count(table)).as(table).isZero();
        }
        reset(lockPublisher);
        long before = acknowledgments(REMEDY);
        rabbit.send("agricontract.contracts", "remedy.finalized", dead);
        awaitAcknowledgments(REMEDY, before + 1);
        assertThat(count("lock_entry")).isEqualTo(1);
        assertThat(count("event_outbox")).isEqualTo(1);
    }
    @Test void canonicalCompletionAndDisputeDeliveryAndReplayAreAcknowledgedOncePerDelivery() throws Exception {
        var completed = ReputationFactConsumerTest.event("contract.settled");
        var dispute = ReputationFactConsumerTest.event("milestone.dispute_resolved");
        FrozenSchemas.assertEvent("contractSettled", completed);
        FrozenSchemas.assertEvent("milestoneDisputeResolved", dispute);
        long completedAcks = acknowledgments(COMPLETED), disputeAcks = acknowledgments(DISPUTE);
        publish(completed); publish(dispute);
        awaitAcknowledgments(COMPLETED, completedAcks + 1);
        awaitAcknowledgments(DISPUTE, disputeAcks + 1);
        publish(completed); publish(dispute);
        awaitAcknowledgments(COMPLETED, completedAcks + 2);
        awaitAcknowledgments(DISPUTE, disputeAcks + 2);
        assertThat(count("completed_contract_fact")).isEqualTo(1);
        assertThat(count("dispute_outcome_fact")).isEqualTo(1);
        verify(facts, times(2)).append(any(CompletedContractFact.class));
        verify(facts, times(2)).append(any(DisputeOutcomeFact.class));
    }
    @Test void brokerDoesNotAcknowledgeUntilTheInsertTransactionHasCommittedAndListenerReturns() throws Exception {
        var entered = new CountDownLatch(1); var permitInsert = new CountDownLatch(1);
        var committed = new CountDownLatch(1); var permitReturn = new CountDownLatch(1);
        doAnswer(call -> {
            entered.countDown(); requireSignal(permitInsert);
            Object result = call.callRealMethod(); // Real MySQL transaction commits inside append.
            committed.countDown(); requireSignal(permitReturn);
            return result;
        }).when(facts).append(any(CompletedContractFact.class));
        long before = acknowledgments(COMPLETED);
        try {
            publish(ReputationFactConsumerTest.event("contract.settled"));
            assertThat(entered.await(10, TimeUnit.SECONDS)).isTrue();
            awaitUnacknowledged(COMPLETED);
            assertThat(count("completed_contract_fact")).isZero();
            assertThat(acknowledgments(COMPLETED)).isEqualTo(before);
            permitInsert.countDown();
            assertThat(committed.await(10, TimeUnit.SECONDS)).isTrue();
            assertThat(count("completed_contract_fact")).isEqualTo(1); // Separate connection sees committed data.
            assertThat(queueStats(COMPLETED).path("messages_unacknowledged").asInt()).isEqualTo(1);
            assertThat(acknowledgments(COMPLETED)).isEqualTo(before);
        } finally {
            permitInsert.countDown(); permitReturn.countDown();
        }
        awaitAcknowledgments(COMPLETED, before + 1);
    }
    @Test void malformedEventIsRejectedToItsOwnDlqWithoutWriting() throws Exception {
        var invalid = ReputationFactConsumerTest.event("contract.settled");
        ((ObjectNode)invalid.get("payload")).remove("buyerId");
        publish(invalid);
        assertDeadLetter(COMPLETED, invalid);
        verifyNoInteractions(facts);
        assertThat(count("completed_contract_fact")).isZero();
        assertThat(rabbit.receive(DISPUTE + ".dlq")).isNull();
    }
    @Test void conflictingFactIsRejectedWithoutRetryOrMutation() throws Exception {
        var original = ReputationFactConsumerTest.event("contract.settled");
        long before = acknowledgments(COMPLETED);
        publish(original); awaitAcknowledgments(COMPLETED, before + 1);
        var conflicting = original.deepCopy();
        ((ObjectNode)conflicting.get("payload")).put("sellerId", java.util.UUID.randomUUID().toString());
        publish(conflicting);
        assertDeadLetter(COMPLETED, conflicting);
        verify(facts, times(2)).append(any(CompletedContractFact.class)); // One initial insert + one permanent failure.
        assertThat(runtime.queryForObject("SELECT seller_id FROM completed_contract_fact", String.class))
                .isEqualTo(original.path("payload").path("sellerId").asText());
        assertThat(count("completed_contract_fact")).isEqualTo(1);
    }
    @Test void transientDatabaseFailuresRetryAndThenCommitExactlyOneFact() throws Exception {
        var attempts = new AtomicInteger();
        doAnswer(call -> {
            if (attempts.incrementAndGet() < 3) throw new DataAccessResourceFailureException("test-only temporary outage");
            return call.callRealMethod();
        }).when(facts).append(any(CompletedContractFact.class));
        long before = acknowledgments(COMPLETED);
        publish(ReputationFactConsumerTest.event("contract.settled"));
        awaitAcknowledgments(COMPLETED, before + 1);
        assertThat(attempts).hasValue(3);
        assertThat(count("completed_contract_fact")).isEqualTo(1);
        assertThat(rabbit.receive(COMPLETED + ".dlq")).isNull();
    }
    @Test void exhaustedDatabaseRetriesDeadLetterAndRecoveryReplayDoesNotDuplicateFacts() throws Exception {
        doThrow(new DataAccessResourceFailureException("test-only unavailable database"))
                .when(facts).append(any(CompletedContractFact.class));
        var event = ReputationFactConsumerTest.event("contract.settled");
        publish(event);
        Message dead = assertDeadLetter(COMPLETED, event);
        verify(facts, times(3)).append(any(CompletedContractFact.class));
        assertThat(count("completed_contract_fact")).isZero();
        reset(facts); // Database recovery; retain the real repository and transaction behavior.
        long before = acknowledgments(COMPLETED);
        rabbit.send("agricontract.contracts", "contract.settled", dead);
        awaitAcknowledgments(COMPLETED, before + 1);
        rabbit.send("agricontract.contracts", "contract.settled", dead);
        awaitAcknowledgments(COMPLETED, before + 2);
        assertThat(count("completed_contract_fact")).isEqualTo(1);
        assertThat(runtime.queryForObject("SELECT source_event_id FROM completed_contract_fact", String.class))
                .isEqualTo(event.get("eventId").asText());
    }
    @Test void brokerUsesOwnedDlxAndCanonicalBindingsWithoutRoutingOverrides() throws Exception {
        var exchange = managementGet("/api/exchanges/%2F/agricontract.reputation.dlx");
        assertThat(exchange.path("type").asText()).isEqualTo("direct");
        assertThat(exchange.path("durable").asBoolean()).isTrue();
        var bindings = managementGet("/api/exchanges/%2F/agricontract.reputation.dlx/bindings/source");
        assertThat(bindings.size()).isEqualTo(10);
        for (String queue : List.of(COMPLETED, DISPUTE, REMEDY, STRUCTURING, STAFF)) {
            var arguments = queueStats(queue).path("arguments");
            assertThat(arguments.path("x-dead-letter-exchange").asText()).isEqualTo("agricontract.reputation.dlx");
            assertThat(arguments.has("x-dead-letter-routing-key")).isFalse();
            assertThat(bindings).anySatisfy(binding -> {
                assertThat(binding.path("destination").asText()).isEqualTo(queue + ".dlq");
                assertThat(binding.path("routing_key").asText()).isEqualTo(queue.substring("reputation-svc.".length()));
            });
            assertThat(bindings).anySatisfy(binding -> {
                assertThat(binding.path("destination").asText()).isEqualTo(queue + ".dlq");
                assertThat(binding.path("routing_key").asText()).isEqualTo(queue);
            });
        }
    }
    @Test void rejectedDirectQueueDeliveryReturnsToItsDeadLetterQueue() {
        var invalid = ReputationFactConsumerTest.event("contract.settled");
        ((ObjectNode) invalid.get("payload")).remove("contractId");
        Message original = ReputationFactConsumerTest.message(invalid);
        original.getMessageProperties().setHeader("x-original-routing-key", "contract.settled");
        rabbit.send("", COMPLETED, original);
        Message dead = rabbit.receive(COMPLETED + ".dlq", 15000);
        assertThat(dead).isNotNull();
        assertThat(dead.getBody()).isEqualTo(original.getBody());
        assertThat(dead.getMessageProperties().getReceivedRoutingKey()).isEqualTo(COMPLETED);
        assertThat(dead.getMessageProperties().getHeaders()).containsEntry("x-original-routing-key", "contract.settled");
    }
    @Test void malformedDisputePreservesItsOwnOriginalKeyAndDlq() throws Exception {
        var invalid = ReputationFactConsumerTest.event("milestone.dispute_resolved");
        ((ObjectNode)invalid.get("payload")).remove("milestoneId");
        publish(invalid);
        assertDeadLetter(DISPUTE, invalid);
        verifyNoInteractions(facts);
        assertThat(count("dispute_outcome_fact")).isZero();
        assertThat(rabbit.receive(COMPLETED + ".dlq")).isNull();
    }
    @Test
    @org.junit.jupiter.api.extension.ExtendWith(org.springframework.boot.test.system.OutputCaptureExtension.class)
    void monitorWarnsAboutRealDlqWithoutConsumingIt(org.springframework.boot.test.system.CapturedOutput output) {
        var invalid = ReputationFactConsumerTest.event("contract.settled");
        ((ObjectNode)invalid.get("payload")).remove("buyerId");
        publish(invalid);
        await().atMost(Duration.ofSeconds(15)).untilAsserted(() ->
                assertThat(brokerAdmin.getQueueInfo(COMPLETED + ".dlq").getMessageCount()).isEqualTo(1));
        monitor.checkDlqDepth();
        assertThat(output.getOut()).contains(
                "event=reputation_dlq_nonempty queue=reputation-svc.contract.settled.dlq messageCount=1");
        assertThat(brokerAdmin.getQueueInfo(COMPLETED + ".dlq").getMessageCount()).isEqualTo(1);
    }
    void publish(ObjectNode event) {
        rabbit.send("agricontract.contracts", event.path("eventType").asText(), ReputationFactConsumerTest.message(event));
    }
    Message assertDeadLetter(String queue, ObjectNode event) {
        Message dead = rabbit.receive(queue + ".dlq", 15000);
        assertThat(dead).isNotNull();
        assertThat(dead.getBody()).isEqualTo(ReputationFactConsumerTest.message(event).getBody());
        assertThat(dead.getMessageProperties().getReceivedExchange()).isEqualTo("agricontract.reputation.dlx");
        assertThat(dead.getMessageProperties().getReceivedRoutingKey()).isEqualTo(event.path("eventType").asText());
        var deaths = dead.getMessageProperties().getXDeathHeader();
        assertThat(deaths).isNotEmpty();
        assertThat(deaths.getFirst().get("queue").toString()).isEqualTo(queue);
        assertThat(deaths.getFirst().get("reason").toString()).isEqualTo("rejected");
        assertThat(deaths.getFirst().get("routing-keys").toString()).isEqualTo("[" + event.path("eventType").asText() + "]");
        return dead;
    }
    int count(String table) { return runtime.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class); }
    void awaitAcknowledgments(String queue, long minimum) {
        await().atMost(Duration.ofSeconds(25)).untilAsserted(() -> {
            JsonNode stats = queueStats(queue);
            assertThat(stats.path("message_stats").path("ack").asLong()).isGreaterThanOrEqualTo(minimum);
            // Management gauges and cumulative counters are sampled independently;
            // an idle queue can retain an old unacked gauge after its ack counter advances.
            // Use the broker's monotonic ack count and a synchronous AMQP queue declaration.
            assertThat(brokerAdmin.getQueueInfo(queue).getMessageCount()).isZero();
        });
    }
    void awaitUnacknowledged(String queue) {
        await().atMost(Duration.ofSeconds(20)).untilAsserted(() ->
                assertThat(queueStats(queue).path("messages_unacknowledged").asInt()).isEqualTo(1));
    }
    long acknowledgments(String queue) throws Exception { return queueStats(queue).path("message_stats").path("ack").asLong(); }
    JsonNode queueStats(String queue) throws Exception {
        return managementGet("/api/queues/%2F/" + queue);
    }
    JsonNode managementGet(String path) throws Exception {
        String credentials = Base64.getEncoder().encodeToString((BROKER_USER + ":" + BROKER_PASSWORD).getBytes(StandardCharsets.UTF_8));
        var request = HttpRequest.newBuilder(URI.create("http://" + RABBIT.getHost() + ":" + RABBIT.getMappedPort(15672)
                + path)).timeout(Duration.ofSeconds(5)).header("Authorization", "Basic " + credentials).build();
        var response = management.send(request, HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(200);
        return json.readTree(response.body());
    }
    static void requireSignal(CountDownLatch latch) throws InterruptedException {
        if (!latch.await(30, TimeUnit.SECONDS)) throw new IllegalStateException("Test coordination timeout");
    }
}
