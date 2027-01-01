package com.agricontract.bank.infrastructure.messaging;

import com.agricontract.bank.BankServiceApplication;
import com.agricontract.bank.application.dto.LedgerCommand;
import com.agricontract.bank.application.dto.LedgerOperation;
import com.agricontract.bank.application.usecase.ProcessLedgerCommandUseCase;
import com.agricontract.bank.domain.model.EntryType;
import com.agricontract.bank.domain.model.FundType;
import com.agricontract.bank.infrastructure.config.RabbitConfiguration;
import com.agricontract.bank.infrastructure.contract.FrozenSchemas;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.containers.RabbitMQContainer;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.MessageDigest;
import java.security.Signature;
import java.security.spec.ECGenParameterSpec;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.awaitility.Awaitility.await;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The whole service on real MySQL (production migrations and grants) and RabbitMQ: verification matrix 1 and 6,
 * results checked against the frozen bank.lock_* schemas.
 */
@SpringBootTest
@AutoConfigureMockMvc
class LedgerCommandFlowIntegrationTest {

    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0.42")
            .withDatabaseName("bank_db").withUsername("bank_migration")
            .withPassword("test-only-migration-password").withEnv("MYSQL_ROOT_HOST", "%");
    static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:3.13-management");
    private static final String MESSAGES = "/api/v1/admin/dlq/bank/messages";
    private static final String DLQ_OPERATOR = UUID.randomUUID().toString();
    private static final String DLQ_ADMIN = UUID.randomUUID().toString();
    static final String RESULTS = "test.bank-lock-results";
    static final ObjectMapper JSON = new ObjectMapper();
    private static final String SECURITY = "test.bank-security";
    private static final String LOCK_CHANGED = "bank.security_lock_changed";
    private static final String KEY_REGISTERED = "bank.verifier_key_registered";
    private static final String LOCK_NOTICE = "notification.security_lock_changed_requested";
    private static final String KEY_ANCHOR = "notification.verifier_key_anchor_requested";
    private static final String ORG_ID = "test-verifier";
    private static final String VERIFIER_EMAIL = "verifier@example.com";
    private static final String ADMIN_EMAIL = "admin@example.com";
    private static final String GATEWAY_SECRET = "test-only-gateway-secret";
    private static final KeyPair VERIFIER_KEY;
    private static final String FINGERPRINT;
    private static final String PUBLIC_KEY_PEM;

    static {
        MYSQL.start();
        RABBIT.start();
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
            generator.initialize(new ECGenParameterSpec("secp256r1"));
            VERIFIER_KEY = generator.generateKeyPair();
            byte[] publicKey = VERIFIER_KEY.getPublic().getEncoded();
            FINGERPRINT = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(publicKey));
            PUBLIC_KEY_PEM = "-----BEGIN PUBLIC KEY-----\n" + Base64.getEncoder().encodeToString(publicKey)
                    + "\n-----END PUBLIC KEY-----";
            bindSecuritySink();
            // Production order: Flyway as the migration account, then ops/grants.sql for the runtime account.
            Flyway.configure().dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword())
                    .locations("classpath:db/migration").load().migrate();
            JdbcTemplate admin = new JdbcTemplate(
                    new DriverManagerDataSource(MYSQL.getJdbcUrl(), "root", MYSQL.getPassword()));
            admin.execute("CREATE USER 'bank_runtime'@'%' IDENTIFIED BY 'test-only-runtime-password'");
            String sql = Files.readString(Path.of("ops/grants.sql")).replaceAll("(?m)--[^\\r\\n]*", "");
            for (String statement : sql.split(";")) {
                if (!statement.isBlank()) admin.execute(statement);
            }
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        properties().forEach((name, value) -> registry.add(name, () -> value));
    }

    private static Map<String, Object> properties() {
        return Map.ofEntries(
                Map.entry("spring.datasource.url", MYSQL.getJdbcUrl()),
                Map.entry("spring.datasource.username", "bank_runtime"),
                Map.entry("spring.datasource.password", "test-only-runtime-password"),
                Map.entry("spring.flyway.user", MYSQL.getUsername()),
                Map.entry("spring.flyway.password", MYSQL.getPassword()),
                Map.entry("spring.rabbitmq.host", RABBIT.getHost()),
                Map.entry("spring.rabbitmq.port", RABBIT.getAmqpPort()),
                Map.entry("spring.rabbitmq.username", RABBIT.getAdminUsername()),
                Map.entry("spring.rabbitmq.password", RABBIT.getAdminPassword()),
                Map.entry("agricontract.eventing.outbox.poll-interval", "PT0.2S"),
                Map.entry("bank.dlq-monitor.enabled", "false"),
                Map.entry("service.internal-secret", "test-only-internal-secret"),
                Map.entry("gateway.internal-secret", GATEWAY_SECRET),
                Map.entry("bank.external-verifier.genesis-public-key", PUBLIC_KEY_PEM),
                Map.entry("bank.external-verifier.org-id", ORG_ID),
                Map.entry("bank.external-verifier.contact-email", VERIFIER_EMAIL),
                Map.entry("bank.external-verifier.admin-email", ADMIN_EMAIL),
                Map.entry("bank.demo-controls.enabled", "true"));
    }

    private static void bindSecuritySink() {
        CachingConnectionFactory connection = new CachingConnectionFactory(RABBIT.getHost(), RABBIT.getAmqpPort());
        connection.setUsername(RABBIT.getAdminUsername());
        connection.setPassword(RABBIT.getAdminPassword());
        try {
            RabbitAdmin admin = new RabbitAdmin(connection);
            TopicExchange exchange = new TopicExchange(RabbitConfiguration.BANK_EXCHANGE);
            Queue sink = new Queue(SECURITY);
            admin.declareExchange(exchange);
            admin.declareQueue(sink);
            for (String routingKey : List.of(KEY_REGISTERED, KEY_ANCHOR, LOCK_CHANGED, LOCK_NOTICE)) {
                admin.declareBinding(BindingBuilder.bind(sink).to(exchange).with(routingKey));
            }
        } finally {
            connection.destroy();
        }
    }

    @Autowired RabbitTemplate rabbit;
    @Autowired AmqpAdmin admin;
    @Autowired JdbcTemplate jdbc;
    @Autowired MockMvc mvc;
    @Autowired ProcessLedgerCommandUseCase useCase;
    @SpyBean OutboxLedgerResultPublisher publisher;
    @SpyBean StructuringPatternConsumer structuringConsumer;

    @BeforeEach
    void bindResultQueue() {
        Queue results = new Queue(RESULTS, false, false, false);
        admin.declareQueue(results);
        TopicExchange exchange = new TopicExchange(RabbitConfiguration.BANK_EXCHANGE);
        for (LedgerOperation operation : LedgerOperation.values()) {
            admin.declareBinding(BindingBuilder.bind(results).to(exchange).with(operation.completed()));
            admin.declareBinding(BindingBuilder.bind(results).to(exchange).with(operation.failed()));
        }
        for (String amlEvent : List.of("bank.large_transaction_flagged", "bank.suspicious_report_created")) {
            admin.declareBinding(BindingBuilder.bind(results).to(exchange).with(amlEvent));
        }
        admin.purgeQueue(RESULTS, false);
    }

    @Test
    void repeatedRequestLocksOnceAndConfirmsEveryTime() throws Exception {
        Map<String, Object> request = LedgerCommandConsumerTest.validRequest();
        String requestId = (String) request.get("eventId");
        send(request);
        send(request);

        List<JsonNode> results = receive(2);
        Integer rows = jdbc.queryForObject("SELECT COUNT(*) FROM ledger_entry WHERE source_event_id = ?",
                Integer.class, requestId);
        String entryId = jdbc.queryForObject("SELECT entry_id FROM ledger_entry WHERE source_event_id = ?",
                String.class, requestId);

        assertThat(rows).isEqualTo(1);
        assertThat(results).extracting(r -> r.get("eventId").asText()).doesNotHaveDuplicates()
                .doesNotContain(requestId);
        for (JsonNode result : results) {
            FrozenSchemas.assertEvent("bankLockCompleted", result);
            assertThat(result.get("causationId").asText()).isEqualTo(requestId);
            assertThat(result.get("correlationId").asText()).isEqualTo(request.get("correlationId"));
            assertThat(result.at("/payload/sourceEventId").asText()).isEqualTo(requestId);
            assertThat(result.at("/payload/ledgerEntryId").asText()).isEqualTo(entryId);
        }
    }

    /**
     * D122 demo switch over the real stack (runtime grants, RabbitMQ): out of money → the milestone lock is answered
     * bank.lock_failed INSUFFICIENT_BALANCE with no ledger row; topped up → the same command, resent, records.
     */
    @Test
    void demoSwitchFailsLocksForTheUserUntilToppedUp() throws Exception {
        Map<String, Object> request =
                LedgerCommandConsumerTest.request("bank.lock_requested", "LOCK_MILESTONE", "MILESTONE_PAYMENT");
        @SuppressWarnings("unchecked") String userId = (String) ((Map<String, Object>) request.get("payload")).get("userId");

        demoSwitch(userId, "{\"insufficient\": true}").andExpect(status().isNoContent());
        demoSwitch(userId, "{\"insufficient\": true}").andExpect(status().isNoContent()); // same value: no-op
        send(request);

        JsonNode failed = receive(1).get(0);
        FrozenSchemas.assertEvent("bankLockFailed", failed);
        assertThat(failed.at("/payload/failureReason").asText()).isEqualTo("INSUFFICIENT_BALANCE");
        assertThat(failed.get("causationId").asText()).isEqualTo(request.get("eventId"));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM ledger_entry WHERE user_id = ?", Integer.class, userId))
                .isZero();

        demoSwitch(userId, "{\"insufficient\": false}").andExpect(status().isNoContent());
        send(request);

        JsonNode completed = receive(1).get(0);
        FrozenSchemas.assertEvent("bankLockCompleted", completed);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM ledger_entry WHERE source_event_id = ?",
                Integer.class, request.get("eventId"))).isEqualTo(1);
    }

    /** D122: other users and release/refund/seize are untouched by one user's switch. */
    @Test
    void demoSwitchOnlyAffectsLocksOfThatUser() throws Exception {
        Map<String, Object> other = LedgerCommandConsumerTest.validRequest();
        Map<String, Object> release =
                LedgerCommandConsumerTest.request("bank.release_requested", "RELEASE_TO_SELLER", "SELLER_DEPOSIT");
        @SuppressWarnings("unchecked") String releaseUser =
                (String) ((Map<String, Object>) release.get("payload")).get("userId");
        demoSwitch(releaseUser, "{\"insufficient\": true}").andExpect(status().isNoContent());

        send(other);
        send(release);

        assertThat(receive(2)).extracting(result -> result.get("eventType").asText())
                .containsExactlyInAnyOrder("bank.lock_completed", "bank.release_completed");
    }

    @Test
    void demoSwitchRequiresTheInternalSecretAndAValidBody() throws Exception {
        String userId = UUID.randomUUID().toString();
        mvc.perform(put("/internal/v1/bank/demo/insufficient-funds/" + userId).contentType(APPLICATION_JSON)
                .content("{\"insufficient\": true}")).andExpect(status().isUnauthorized());
        for (String body : List.of("", "{}", "{\"insufficient\": \"yes\"}", "{\"insufficient\": true, \"x\": 1}",
                "[true]", "not json")) {
            demoSwitch(userId, body).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        }
        demoSwitch("not-a-uuid", "{\"insufficient\": true}").andExpect(status().isBadRequest());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM demo_insufficient_funds WHERE user_id = ?",
                Integer.class, userId)).isZero();
    }

    private ResultActions demoSwitch(String userId, String body) throws Exception {
        return mvc.perform(put("/internal/v1/bank/demo/insufficient-funds/" + userId)
                .header("X-Internal-Secret", "test-only-internal-secret").contentType(APPLICATION_JSON).content(body));
    }

    @ParameterizedTest
    @CsvSource({"500000000.00, 1", "499999999.99, 0"})
    void flagsTransfersAtTheThresholdAndCompletesBothAmounts(String amount, int expectedFlags) throws Exception {
        Map<String, Object> request = transferRequest(amount);
        send(request);

        List<JsonNode> results = receive(1 + expectedFlags);
        JsonNode completed = results.stream()
                .filter(result -> "bank.lock_completed".equals(result.get("eventType").asText()))
                .findFirst().orElseThrow();
        FrozenSchemas.assertEvent("bankLockCompleted", completed);
        List<JsonNode> flags = outboxEvents("bank.large_transaction_flagged", request.get("eventId"));
        assertThat(flags).hasSize(expectedFlags);
        if (expectedFlags == 1) {
            JsonNode flag = flags.getFirst();
            FrozenSchemas.assertEvent("bankLargeTransactionFlagged", flag);
            JsonNode payload = flag.get("payload");
            String entryId = jdbc.queryForObject("SELECT entry_id FROM ledger_entry WHERE source_event_id = ?",
                    String.class, request.get("eventId"));
            JsonNode requestPayload = JSON.valueToTree(request.get("payload"));
            assertThat(payload.get("transferId").asText()).isEqualTo(entryId);
            assertThat(payload.get("relatedEntryId").asText()).isEqualTo(entryId);
            assertThat(payload.get("contractId")).isEqualTo(requestPayload.get("contractId"));
            assertThat(payload.get("userId")).isEqualTo(requestPayload.get("userId"));
            assertThat(payload.get("transferType")).isEqualTo(requestPayload.get("entryType"));
            assertThat(payload.get("amount").asText()).isEqualTo(amount);
            assertThat(payload.get("occurredAt")).isEqualTo(flag.get("occurredAt"));
        }
    }

    @Test
    void repeatedLargeTransferWritesOneEntryAndOneFlag() throws Exception {
        Map<String, Object> request = transferRequest("500000000.00");
        send(request);
        send(request);

        List<JsonNode> results = receive(3);
        assertThat(results).extracting(result -> result.get("eventType").asText())
                .containsExactlyInAnyOrder("bank.lock_completed", "bank.large_transaction_flagged",
                        "bank.lock_completed");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM ledger_entry WHERE source_event_id = ?",
                Integer.class, request.get("eventId"))).isEqualTo(1);
        assertThat(outboxEvents("bank.large_transaction_flagged", request.get("eventId"))).hasSize(1);
    }

    @Test
    void ledgerRuleViolationIsAnsweredWithLockFailed() throws Exception {
        Map<String, Object> request = LedgerCommandConsumerTest.validRequest();
        @SuppressWarnings("unchecked") Map<String, Object> payload = (Map<String, Object>) request.get("payload");
        payload.put("entryType", "LOCK_MILESTONE");
        payload.put("fundType", "MILESTONE_PAYMENT"); // a milestone lock with no milestoneId
        send(request);

        JsonNode result = receive(1).get(0);
        FrozenSchemas.assertEvent("bankLockFailed", result);
        assertThat(result.get("eventType").asText()).isEqualTo("bank.lock_failed");
        assertThat(result.at("/payload/failureReason").asText()).contains("milestoneId");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM ledger_entry WHERE source_event_id = ?",
                Integer.class, request.get("eventId"))).isZero();
    }

    /** #124: seller deposit back to the seller (D41 activation refund) → one entry, bank.release_completed. */
    @Test
    void releaseRequestWritesOneEntryAndConfirmsAsReleaseCompleted() throws Exception {
        Map<String, Object> request =
                LedgerCommandConsumerTest.request("bank.release_requested", "RELEASE_TO_SELLER", "SELLER_DEPOSIT");
        send(request);

        JsonNode result = receive(1).get(0);
        FrozenSchemas.assertEvent("bankReleaseCompleted", result);
        assertThat(result.get("causationId").asText()).isEqualTo(request.get("eventId"));
        assertThat(jdbc.queryForObject("SELECT entry_type FROM ledger_entry WHERE source_event_id = ?",
                String.class, request.get("eventId"))).isEqualTo("RELEASE_TO_SELLER");
    }

    /** #138 refund leg: buyer deposit back to the buyer → one entry, bank.refund_completed. */
    @Test
    void refundRequestWritesOneEntryAndConfirmsAsRefundCompleted() throws Exception {
        Map<String, Object> request =
                LedgerCommandConsumerTest.request("bank.refund_requested", "REFUND_TO_BUYER", "BUYER_DEPOSIT");
        send(request);
        send(request);

        List<JsonNode> results = receive(2);
        for (JsonNode result : results) {
            FrozenSchemas.assertEvent("bankRefundCompleted", result);
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM ledger_entry WHERE source_event_id = ?",
                Integer.class, request.get("eventId"))).isEqualTo(1);
    }

    /** A refund that breaks a ledger rule (a seller deposit cannot be refunded to the buyer) → bank.refund_failed. */
    @Test
    void refundBreakingALedgerRuleIsAnsweredWithRefundFailed() throws Exception {
        Map<String, Object> request =
                LedgerCommandConsumerTest.request("bank.refund_requested", "REFUND_TO_BUYER", "SELLER_DEPOSIT");
        send(request);

        JsonNode result = receive(1).get(0);
        FrozenSchemas.assertEvent("bankRefundFailed", result);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM ledger_entry WHERE source_event_id = ?",
                Integer.class, request.get("eventId"))).isZero();
    }

    /** #138: a penalty leg → one entry, bank.seize_completed; the same leg under a new eventId gets no answer. */
    @Test
    void seizeRequestWritesOneEntryAndAppliesTheLegOnce() throws Exception {
        Map<String, Object> request =
                LedgerCommandConsumerTest.seizeRequest("CONTRACTUAL_PENALTY", "MILESTONE_PAYMENT");
        send(request);
        send(request);

        for (JsonNode result : receive(2)) {
            FrozenSchemas.assertEvent("bankSeizeCompleted", result);
            assertThat(result.get("eventType").asText()).isEqualTo("bank.seize_completed");
        }

        @SuppressWarnings("unchecked") Map<String, Object> payload = (Map<String, Object>) request.get("payload");
        Map<String, Object> again = LedgerCommandConsumerTest.seizeRequest("CONTRACTUAL_PENALTY", "MILESTONE_PAYMENT");
        @SuppressWarnings("unchecked") Map<String, Object> againPayload = (Map<String, Object>) again.get("payload");
        againPayload.put("remedyLegId", payload.get("remedyLegId"));
        send(again);

        assertThat(rabbit.receive(RESULTS, 2_000)).isNull();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM ledger_entry WHERE remedy_leg_id = ?",
                Integer.class, payload.get("remedyLegId"))).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM ledger_entry WHERE source_event_id = ?",
                Integer.class, again.get("eventId"))).isZero();
    }

    /** A forfeiture of a milestone payment breaks the fund rule → bank.seize_failed, no entry, no DLQ. */
    @Test
    void seizeBreakingAFundRuleIsAnsweredWithSeizeFailed() throws Exception {
        Map<String, Object> request =
                LedgerCommandConsumerTest.seizeRequest("DEPOSIT_FORFEITURE", "MILESTONE_PAYMENT");
        send(request);

        JsonNode result = receive(1).get(0);
        FrozenSchemas.assertEvent("bankSeizeFailed", result);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM ledger_entry WHERE source_event_id = ?",
                Integer.class, request.get("eventId"))).isZero();
    }

    /** D23: escrow's release/refund result queues exist before escrow consumes them, so the outbox never stalls. */
    @Test
    void resultsReachTheQueuesDeclaredAheadForEscrow() throws Exception {
        admin.purgeQueue("escrow-svc.bank.release_completed", false);
        send(LedgerCommandConsumerTest.request("bank.release_requested", "RELEASE_TO_SELLER", "SELLER_DEPOSIT"));

        receive(1);
        assertThat(rabbit.receive("escrow-svc.bank.release_completed", 10_000)).isNotNull();
    }

    @Test
    void unreadableRequestGoesToTheDlqWithoutAnyResult() throws Exception {
        Map<String, Object> request = LedgerCommandConsumerTest.validRequest();
        request.remove("correlationId");
        send(request);

        deadLetter(RabbitConfiguration.LOCK_REQUEST_QUEUE, request.get("eventId"));
        assertThat(rabbit.receive(RESULTS, 1_000)).isNull();
    }

    /** D22 (#416): the ledger entry and its result commit together; an outbox failure leaves no entry behind. */
    @Test
    void outboxFailureRollsTheLedgerEntryBack() {
        String eventId = UUID.randomUUID().toString();
        LedgerCommand command = new LedgerCommand(eventId, UUID.randomUUID().toString(),
                UUID.randomUUID().toString(), null, UUID.randomUUID().toString(), EntryType.LOCK_BUYER_DEPOSIT,
                FundType.BUYER_DEPOSIT, null, null, new BigDecimal("1000000"), eventId);
        doThrow(new IllegalStateException("outbox down")).when(publisher).completed(any(), any());
        try {
            assertThatThrownBy(() -> useCase.execute(command)).hasMessage("outbox down");
        } finally {
            reset(publisher);
        }

        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM ledger_entry WHERE source_event_id = ?",
                Integer.class, eventId)).isZero();
    }

    @Test
    void structuringPatternCreatesAnAppendOnlyReportAndPublishesItsHash() throws Exception {
        String auditQueue = "audit-svc.bank.suspicious_report_created";
        admin.purgeQueue(auditQueue, false);
        Map<String, Object> event = structuringPattern();
        FrozenSchemas.assertEvent("analyticsStructuringPatternDetected", JSON.valueToTree(event));
        send(RabbitConfiguration.ANALYTICS_EXCHANGE, event);

        JsonNode published = receive(1).getFirst();
        FrozenSchemas.assertEvent("bankSuspiciousReportCreated", published);
        Message auditMessage = rabbit.receive(auditQueue, 5_000);
        assertThat(auditMessage).isNotNull();
        assertThat(JSON.readTree(auditMessage.getBody())).isEqualTo(published);

        Map<String, Object> row = jdbc.queryForMap("""
                SELECT * FROM suspicious_transaction_report WHERE source_event_id = ?
                """, event.get("eventId"));
        JsonNode input = JSON.valueToTree(event.get("payload"));
        JsonNode output = published.get("payload");
        assertThat(output.get("buyerId")).isEqualTo(input.get("buyerId"));
        assertThat(output.get("sellerId")).isEqualTo(input.get("sellerId"));
        assertThat(output.get("windowEnd")).isEqualTo(input.get("windowEnd"));
        assertThat(published.get("causationId").asText()).isEqualTo(event.get("eventId"));
        assertThat(published.get("correlationId").asText()).isEqualTo(event.get("correlationId"));
        assertThat(published.get("aggregateId").asText()).isEqualTo(row.get("report_id"));
        assertThat(row).containsEntry("buyer_id", input.get("buyerId").asText())
                .containsEntry("seller_id", input.get("sellerId").asText())
                .containsEntry("near_threshold_count", 3L);
        JsonNode storedIds = JSON.readTree((String) row.get("contract_ids"));
        assertThat(storedIds).extracting(JsonNode::asText)
                .containsExactly(input.at("/contractIds/1").asText(), input.at("/contractIds/0").asText());
        assertThat(utc(row, "window_start")).isEqualTo(input.get("windowStart").asText());
        assertThat(utc(row, "window_end")).isEqualTo(input.get("windowEnd").asText());
        assertThat(utc(row, "detected_at")).isEqualTo("2026-11-29T12:00:00.123456Z");

        // Recompute independently with the stored values, not the incoming message or production hash helper.
        var canonical = new TreeMap<>(Map.of(
                "reportId", row.get("report_id"),
                "sourceEventId", row.get("source_event_id"),
                "buyerId", row.get("buyer_id"),
                "sellerId", row.get("seller_id"),
                "contractIds", storedIds,
                "nearThresholdCount", row.get("near_threshold_count"),
                "windowStart", utc(row, "window_start"),
                "windowEnd", utc(row, "window_end"),
                "detectedAt", utc(row, "detected_at"),
                "createdAt", utc(row, "created_at")));
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(JSON.writeValueAsBytes(canonical));
        String expectedHash = HexFormat.of().formatHex(digest);
        assertThat(row.get("report_hash")).isEqualTo(expectedHash);
        assertThat(output.get("reportHash").asText()).isEqualTo(expectedHash);
        assertThat(outboxTypesCausedBy(event.get("eventId"))).containsExactly("bank.suspicious_report_created");
    }

    @Test
    void repeatedStructuringEventAndRepeatedPairWindowProduceOneReport() throws Exception {
        Map<String, Object> original = structuringPattern();
        Map<String, Object> samePairWindow = new HashMap<>(original);
        samePairWindow.put("eventId", UUID.randomUUID().toString());
        // Reuse the source event ID with a different window to exercise the other unique key independently.
        Map<String, Object> sameSource = new HashMap<>(original);
        Map<String, Object> differentWindow = structuringPayload(sameSource);
        differentWindow.put("windowEnd", "2026-11-28T00:00:00Z");
        sameSource.put("payload", differentWindow);
        send(RabbitConfiguration.ANALYTICS_EXCHANGE, original);
        send(RabbitConfiguration.ANALYTICS_EXCHANGE, original);
        send(RabbitConfiguration.ANALYTICS_EXCHANGE, samePairWindow);
        send(RabbitConfiguration.ANALYTICS_EXCHANGE, sameSource);

        assertThat(receive(1).getFirst().get("causationId").asText()).isEqualTo(original.get("eventId"));
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                verify(structuringConsumer, times(4)).onStructuringPatternDetected(any(Message.class)));
        assertThat(rabbit.receive(RESULTS, 1_000)).isNull();
        assertThat(jdbc.queryForObject("""
                SELECT COUNT(*) FROM suspicious_transaction_report WHERE buyer_id = ? AND seller_id = ?
                """, Integer.class, structuringPayload(original).get("buyerId"),
                structuringPayload(original).get("sellerId"))).isEqualTo(1);
        assertThat(outboxTypesCausedBy(original.get("eventId"))).containsExactly("bank.suspicious_report_created");
        assertThat(outboxTypesCausedBy(samePairWindow.get("eventId"))).isEmpty();
    }

    @Test
    void malformedStructuringPayloadGoesStraightToItsDlq() throws Exception {
        Map<String, Object> event = structuringPattern();
        Map<String, Object> payload = structuringPayload(event);
        payload.put("nearThresholdCount", "3");
        event.put("payload", payload);
        send(RabbitConfiguration.ANALYTICS_EXCHANGE, event);

        deadLetter(RabbitConfiguration.STRUCTURING_PATTERN_QUEUE, event.get("eventId"));
        verify(structuringConsumer).onStructuringPatternDetected(any(Message.class));
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM suspicious_transaction_report WHERE source_event_id = ?",
                Integer.class, event.get("eventId"))).isZero();
        assertThat(outboxTypesCausedBy(event.get("eventId"))).isEmpty();
    }

    private static Map<String, Object> structuringPattern() {
        return new HashMap<>(Map.of(
                "eventId", UUID.randomUUID().toString(),
                "eventType", RabbitConfiguration.STRUCTURING_PATTERN_KEY,
                "eventVersion", 1,
                "occurredAt", "2026-11-29T12:00:00Z",
                "correlationId", UUID.randomUUID().toString(),
                "producer", "analytics-service",
                "aggregateId", UUID.randomUUID().toString(),
                "payload", Map.of(
                        "buyerId", UUID.randomUUID().toString(),
                        "sellerId", UUID.randomUUID().toString(),
                        "contractIds", List.of("f0000000-0000-4000-8000-000000000001",
                                "a0000000-0000-4000-8000-000000000001"),
                        "nearThresholdCount", 3,
                        "windowStart", "2026-09-01T00:00:00Z",
                        "windowEnd", "2026-11-29T00:00:00Z",
                        "detectedAt", "2026-11-29T19:00:00.123456789+07:00")));
    }

    private static Map<String, Object> structuringPayload(Map<String, Object> event) {
        @SuppressWarnings("unchecked") Map<String, Object> payload = (Map<String, Object>) event.get("payload");
        return new HashMap<>(payload);
    }

    private static String utc(Map<String, Object> row, String column) {
        return ((LocalDateTime) row.get(column)).toInstant(ZoneOffset.UTC).toString();
    }

    private List<String> outboxTypesCausedBy(Object causeId) {
        return jdbc.queryForList("""
                SELECT event_type FROM event_outbox
                WHERE JSON_UNQUOTE(JSON_EXTRACT(envelope, '$.causationId')) = ?
                """, String.class, causeId);
    }

    private static Map<String, Object> transferRequest(String amount) {
        Map<String, Object> request = LedgerCommandConsumerTest.validRequest();
        @SuppressWarnings("unchecked") Map<String, Object> payload = (Map<String, Object>) request.get("payload");
        payload.put("amount", amount);
        return request;
    }

    private List<JsonNode> outboxEvents(String eventType, Object causeId) throws Exception {
        var events = new ArrayList<JsonNode>();
        for (String envelope : jdbc.queryForList("""
                SELECT envelope FROM event_outbox WHERE event_type = ?
                    AND JSON_UNQUOTE(JSON_EXTRACT(envelope, '$.causationId')) = ?
                """, String.class, eventType, causeId)) {
            events.add(JSON.readTree(envelope));
        }
        return events;
    }

    @ParameterizedTest
    @EnumSource(VerifierRejection.class)
    void emergencyEndpointReturnsExactVerifierError(VerifierRejection rejection) throws Exception {
        String nonce = UUID.randomUUID().toString();
        String lock = signedRequest("LOCK", Instant.now(), nonce);
        String endpoint = "lock";
        boolean prelocked = rejection == VerifierRejection.REPLAY || rejection == VerifierRejection.ALREADY_LOCKED;
        if (prelocked) {
            emergency("lock", lock).andExpect(status().isNoContent());
        }
        try {
            String body = switch (rejection) {
                case UNKNOWN_KEY -> lock.replace(FINGERPRINT, "unknown");
                case BAD_SIGNATURE -> {
                    var request = (ObjectNode) JSON.readTree(lock);
                    request.put("signature", Base64.getUrlEncoder().withoutPadding().encodeToString(new byte[64]));
                    yield request.toString();
                }
                case ACTION_MISMATCH, NOT_LOCKED -> signedRequest("UNLOCK", Instant.now(), nonce);
                case OLD_TIMESTAMP -> signedRequest("LOCK", Instant.now().minusSeconds(301), nonce);
                case REPLAY -> lock;
                case ALREADY_LOCKED -> signedRequest("LOCK");
                case TOO_LARGE -> " ".repeat(65_537);
                case MALFORMED_JSON -> "{\"signedPayload\":";
                case NON_STRING -> lock.replace("\"test reason\"", "42");
            };
            if (rejection == VerifierRejection.NOT_LOCKED) {
                endpoint = "unlock";
            }
            var request = emergencyRequest(endpoint, body);
            if (rejection == VerifierRejection.BAD_SIGNATURE) {
                request.header("X-Gateway-Secret", "test-gateway-secret");
            }
            var result = mvc.perform(request)
                    .andExpect(status().is(rejection.status))
                    .andExpect(jsonPath("$.code").value(rejection.code))
                    .andReturn();
            FrozenSchemas.assertApiSchema("ErrorEnvelope", JSON.readTree(result.getResponse().getContentAsByteArray()));
        } finally {
            if (prelocked) {
                emergency("unlock", signedRequest("UNLOCK")).andExpect(status().isNoContent());
            }
        }
    }

    @Test
    void canonicalSignatureWithUnsortedKeysAndEscapedUnicodeReasonPublishesEachTransitionOnce() throws Exception {
        String nonce = UUID.randomUUID().toString();
        String timestamp = Instant.now().toString();
        String reason = "Verifier said \"lock\" at C:\\bank\013 café 🌾";
        Map<String, String> payload = new LinkedHashMap<>();
        payload.put("timestamp", timestamp);
        payload.put("reason", reason);
        payload.put("nonce", nonce);
        payload.put("action", "LOCK");
        String canonical = ("{\"action\":\"LOCK\",\"nonce\":\"%s\","
                + "\"reason\":\"Verifier said \\\"lock\\\" at C:\\\\bank\\u000b café 🌾\",\"timestamp\":\"%s\"}")
                .formatted(nonce, timestamp);
        String lock = signedRequest(payload, canonical);
        FrozenSchemas.assertApiSchema("ExternalVerifierRequest", JSON.readTree(lock));

        emergency("lock", lock).andExpect(status().isNoContent());
        String unlockNonce = UUID.randomUUID().toString();
        String unlock = signedRequest("UNLOCK", Instant.now(), unlockNonce);
        try {
            emergency("lock", lock).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NONCE_REPLAYED"));
        } finally {
            emergency("unlock", unlock).andExpect(status().isNoContent());
        }
        emergency("unlock", unlock).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("NONCE_REPLAYED"));

        assertTransition(nonce, "LOCKED", JSON.readTree(lock).get("signedPayload"));
        assertTransition(unlockNonce, "UNLOCKED", JSON.readTree(unlock).get("signedPayload"));
    }

    @Test
    void ledgerFreezesAllNewRequestsAndPreservesReplayConfirmationThenResumes() throws Exception {
        Map<String, Object> before = LedgerCommandConsumerTest.validRequest();
        send(before);
        JsonNode recorded = receive(1).getFirst();
        FrozenSchemas.assertEvent("bankLockCompleted", recorded);

        emergency("lock", signedRequest("LOCK")).andExpect(status().isNoContent());
        try {
            send(before);
            JsonNode replay = receive(1).getFirst();
            FrozenSchemas.assertEvent("bankLockCompleted", replay);
            assertThat(replay.at("/payload/ledgerEntryId")).isEqualTo(recorded.at("/payload/ledgerEntryId"));

            assertFrozen(LedgerCommandConsumerTest.validRequest(), "bankLockFailed");
            assertFrozen(LedgerCommandConsumerTest.request("bank.release_requested", "RELEASE_TO_SELLER", "SELLER_DEPOSIT"),
                    "bankReleaseFailed");
            assertFrozen(LedgerCommandConsumerTest.request("bank.refund_requested", "REFUND_TO_BUYER", "BUYER_DEPOSIT"),
                    "bankRefundFailed");
            assertFrozen(LedgerCommandConsumerTest.seizeRequest("CONTRACTUAL_PENALTY", "MILESTONE_PAYMENT"),
                    "bankSeizeFailed");
        } finally {
            emergency("unlock", signedRequest("UNLOCK")).andExpect(status().isNoContent());
        }

        Map<String, Object> after = LedgerCommandConsumerTest.validRequest();
        send(after);
        FrozenSchemas.assertEvent("bankLockCompleted", receive(1).getFirst());
        assertThat(ledgerEntryCount(after)).isEqualTo(1);
    }

    /** #912: ADMIN reads the lock state and who changed it, through the restricted runtime account. */
    @Test
    void adminReadsTheLockStateAndItsHistory() throws Exception {
        emergency("lock", signedRequest("LOCK")).andExpect(status().isNoContent());
        JsonNode locked;
        try {
            locked = lockStatus();
        } finally {
            emergency("unlock", signedRequest("UNLOCK")).andExpect(status().isNoContent());
        }
        assertThat(locked.get("locked").asBoolean()).isTrue();
        assertThat(locked.at("/history/0/action").asText()).isEqualTo("LOCKED");
        assertThat(locked.at("/history/0/reason").asText()).isEqualTo("test reason");
        assertThat(locked.at("/history/0/verifierOrgId").asText()).isEqualTo(ORG_ID);
        assertThat(locked.get("since")).isEqualTo(locked.at("/history/0/occurredAt"));

        JsonNode unlocked = lockStatus();
        assertThat(unlocked.get("locked").asBoolean()).isFalse();
        assertThat(unlocked.get("since").isNull()).isTrue();
        assertThat(unlocked.at("/history/0/action").asText()).isEqualTo("UNLOCKED");
        assertThat(unlocked.at("/history/0/reason").asText()).isEqualTo("test reason");
        assertThat(unlocked.at("/history/0/verifierOrgId").asText()).isEqualTo(ORG_ID);
        assertThat(unlocked.at("/history/1")).isEqualTo(locked.at("/history/0"));
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource({
            "BUYER,403", "SELLER,403", "INSPECTOR,403", "OPERATOR,403", "ARBITRATOR,403", "'BUYER,ADMIN',200"})
    void onlyAdminReadsTheLockState(String roles, int expected) throws Exception {
        mvc.perform(lockStatusRequest(GATEWAY_SECRET, roles)).andExpect(status().is(expected));
    }

    @Test
    void lockStateNeedsTheGatewaySecret() throws Exception {
        for (var request : List.of(lockStatusRequest("wrong", "ADMIN"),
                org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/admin/security/locks"))) {
            var result = mvc.perform(request).andExpect(status().isUnauthorized()).andReturn();
            FrozenSchemas.assertApiSchema("ErrorEnvelope", JSON.readTree(result.getResponse().getContentAsByteArray()));
        }
    }

    private JsonNode lockStatus() throws Exception {
        var result = mvc.perform(lockStatusRequest(GATEWAY_SECRET, "ADMIN")).andExpect(status().isOk()).andReturn();
        JsonNode body = JSON.readTree(result.getResponse().getContentAsByteArray());
        FrozenSchemas.assertApiSchema("SystemLockStatus", body);
        return body;
    }

    private static org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder lockStatusRequest(
            String secret, String roles) {
        return org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/admin/security/locks")
                .header("X-Gateway-Secret", secret).header("X-User-Id", UUID.randomUUID().toString())
                .header("X-User-Role", roles);
    }

    @Test
    void genesisRegistrationPublishesFrozenEventsOnlyOnFirstStartup() throws Exception {
        assertThat(jdbc.queryForList("SELECT key_id FROM verifier_public_key", String.class)).containsExactly(FINGERPRINT);
        JsonNode registered = publishedOnce(KEY_REGISTERED, null);
        JsonNode anchor = publishedOnce(KEY_ANCHOR, null);
        FrozenSchemas.assertEvent("bankVerifierKeyRegistered", registered);
        FrozenSchemas.assertNotification("verifierKeyAnchorRequested", anchor);
        assertThat(registered.at("/payload/publicKeyFingerprint").asText()).isEqualTo(FINGERPRINT);
        assertThat(registered.at("/payload/rotationSignedByOldKey").isNull()).isTrue();
        assertThat(anchor.at("/payload/publicKeyFingerprint").asText()).isEqualTo(FINGERPRINT);
        assertThat(anchor.at("/payload/recipientEmail").asText()).isEqualTo(VERIFIER_EMAIL);

        String[] arguments = properties().entrySet().stream()
                .map(e -> "--" + e.getKey() + "=" + e.getValue()).toArray(String[]::new);
        try (var restarted = new SpringApplicationBuilder(BankServiceApplication.class).web(WebApplicationType.NONE)
                .run(arguments)) {
            assertThat(restarted.isActive()).isTrue();
            assertThat(publishedOnce(KEY_REGISTERED, null)).isEqualTo(registered);
            assertThat(publishedOnce(KEY_ANCHOR, null)).isEqualTo(anchor);
        }
    }

    private void assertTransition(String nonce, String action, JsonNode signedPayload) throws Exception {
        JsonNode event = publishedOnce(LOCK_CHANGED, nonce);
        JsonNode notice = publishedOnce(LOCK_NOTICE, nonce);
        FrozenSchemas.assertEvent("bankSecurityLockChanged", event);
        FrozenSchemas.assertNotification("securityLockChangedRequested", notice);
        assertThat(event.at("/payload/action").asText()).isEqualTo(action);
        assertThat(event.at("/payload/reason")).isEqualTo(signedPayload.get("reason"));
        assertThat(event.at("/payload/verifierOrgId").asText()).isEqualTo(ORG_ID);
        assertThat(event.at("/payload/signedPayload")).isEqualTo(signedPayload);
        assertThat(notice.at("/payload/action").asText()).isEqualTo(action);
        assertThat(notice.at("/payload/recipients")).hasSize(2);
        assertThat(notice.at("/payload/recipients/0/email").asText()).isEqualTo(ADMIN_EMAIL);
        assertThat(notice.at("/payload/recipients/0/role").asText()).isEqualTo("ADMIN");
        assertThat(notice.at("/payload/recipients/1/email").asText()).isEqualTo(VERIFIER_EMAIL);
        assertThat(notice.at("/payload/recipients/1/role").asText()).isEqualTo("SOFTWARE_BUYER");
    }

    private JsonNode publishedOnce(String eventType, String cause) throws Exception {
        String sql = "SELECT envelope FROM event_outbox WHERE event_type = ?";
        List<Object> args = new ArrayList<>(List.of(eventType));
        if (cause != null) {
            sql += " AND JSON_UNQUOTE(JSON_EXTRACT(envelope, '$.causationId')) = ?";
            args.add(cause);
        }
        String where = sql;
        await().atMost(Duration.ofSeconds(20)).untilAsserted(() -> assertThat(
                jdbc.queryForList(where + " AND status = 'PUBLISHED'", String.class, args.toArray())).hasSize(1));
        List<String> envelopes = jdbc.queryForList(where, String.class, args.toArray());
        assertThat(envelopes).hasSize(1);
        return JSON.readTree(envelopes.getFirst());
    }

    private void assertFrozen(Map<String, Object> request, String schema) throws Exception {
        send(request);
        JsonNode result = receive(1).getFirst();
        FrozenSchemas.assertEvent(schema, result);
        assertThat(result.at("/payload/failureReason").asText()).isEqualTo("SYSTEM_LOCKED");
        assertThat(result.at("/payload/sourceEventId").asText()).isEqualTo(request.get("eventId"));
        assertThat(ledgerEntryCount(request)).isZero();
    }

    private int ledgerEntryCount(Map<String, Object> request) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM ledger_entry WHERE source_event_id = ?",
                Integer.class, request.get("eventId"));
    }

    private ResultActions emergency(String action, String body) throws Exception {
        return mvc.perform(emergencyRequest(action, body));
    }

    private static MockHttpServletRequestBuilder emergencyRequest(String action, String body) {
        return post("/api/v1/security/emergency-" + action).contentType(APPLICATION_JSON)
                .content(body.getBytes(StandardCharsets.UTF_8));
    }

    private static String signedRequest(String action) throws Exception {
        return signedRequest(action, Instant.now(), UUID.randomUUID().toString());
    }

    private static String signedRequest(String action, Instant timestamp, String nonce) throws Exception {
        Map<String, String> payload = new TreeMap<>(Map.of(
                "action", action, "reason", "test reason", "timestamp", timestamp.toString(), "nonce", nonce));
        return signedRequest(payload, JSON.writeValueAsString(payload));
    }

    private static String signedRequest(Map<String, String> payload, String canonical) throws Exception {
        Signature signer = Signature.getInstance("SHA256withECDSAinP1363Format");
        signer.initSign(VERIFIER_KEY.getPrivate());
        signer.update(canonical.getBytes(StandardCharsets.UTF_8));
        String signature = Base64.getUrlEncoder().withoutPadding().encodeToString(signer.sign());
        return JSON.writeValueAsString(Map.of("keyId", FINGERPRINT, "signedPayload", payload, "signature", signature));
    }

    private enum VerifierRejection {
        UNKNOWN_KEY(401, "EXTERNAL_KEY_UNKNOWN"),
        BAD_SIGNATURE(401, "EXTERNAL_SIGNATURE_INVALID"),
        ACTION_MISMATCH(401, "EXTERNAL_SIGNATURE_INVALID"),
        OLD_TIMESTAMP(401, "SIGNATURE_TIMESTAMP_OUT_OF_WINDOW"),
        REPLAY(409, "NONCE_REPLAYED"),
        ALREADY_LOCKED(409, "SYSTEM_ALREADY_LOCKED"),
        NOT_LOCKED(409, "SYSTEM_NOT_LOCKED"),
        TOO_LARGE(413, "PAYLOAD_TOO_LARGE"),
        MALFORMED_JSON(400, "VALIDATION_ERROR"),
        NON_STRING(400, "VALIDATION_ERROR");

        private final int status;
        private final String code;

        VerifierRejection(int status, String code) {
            this.status = status;
            this.code = code;
        }
    }


    private void send(Map<String, Object> event) throws Exception {
        send(RabbitConfiguration.ESCROW_EXCHANGE, event);
    }

    private void send(String exchange, Map<String, Object> event) throws Exception {
        Message message = MessageBuilder.withBody(JSON.writeValueAsBytes(event))
                .setContentType(MessageProperties.CONTENT_TYPE_JSON).build();
        rabbit.send(exchange, (String) event.get("eventType"), message);
    }

    private List<JsonNode> receive(int count) {
        List<JsonNode> results = new ArrayList<>();
        await().atMost(Duration.ofSeconds(20)).until(() -> {
            Message message = rabbit.receive(RESULTS, 500);
            if (message != null) results.add(JSON.readTree(message.getBody()));
            return results.size() >= count;
        });
        return results;
    }

    // ---- #258: DLQ replay ----

    @Test
    void aDeadLetterIsReplayedOnlyWithAnAdmin_andASecondFailureComesBackToItsRow() throws Exception {
        String id = offContractMessage(RabbitConfiguration.RELEASE_REQUEST_QUEUE);

        act(id, "replay", "OPERATOR", "").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PROPOSED"));
        act(id, "decision", "OPERATOR", "\"approve\":true,").andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        act(id, "decision", "ADMIN", "\"approve\":true,").andExpect(status().isOk());

        await().atMost(Duration.ofSeconds(20)).until(() -> jdbc.queryForObject("SELECT failure_count FROM dead_letter"
                + " WHERE dead_letter_id = ? AND status = 'OPEN'", Integer.class, id), count -> count == 2);
        act(id, "park", "OPERATOR", "").andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PARKED"));
        act(id, "park", "OPERATOR", "").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DEAD_LETTER_STATE_CONFLICT"));
    }

    @Test
    void aLockedOperatorLosesTheirProposal() throws Exception {
        String id = offContractMessage(RabbitConfiguration.RELEASE_REQUEST_QUEUE);
        act(id, "replay", "OPERATOR", "").andExpect(jsonPath("$.status").value("PROPOSED"));

        rabbit.send("agricontract.user", "user.staff_account_changed", MessageBuilder.withBody(
                JSON.writeValueAsBytes(staffLocked(DLQ_OPERATOR)))
                .setContentType(MessageProperties.CONTENT_TYPE_JSON).build());

        await().atMost(Duration.ofSeconds(20)).until(() -> "OPEN".equals(jdbc.queryForObject(
                "SELECT status FROM dead_letter WHERE dead_letter_id = ?", String.class, id)));
    }

    @Test
    void deadLetters_onlyForStaffThroughTheGateway_andBadRequestsAre4xx() throws Exception {
        for (String role : List.of("BUYER", "SELLER", "INSPECTOR", "ARBITRATOR")) {
            mvc.perform(as(get(MESSAGES), role)).andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value("FORBIDDEN"));
        }
        for (String role : List.of("OPERATOR", "ADMIN")) {
            mvc.perform(as(get(MESSAGES), role)).andExpect(status().isOk());
        }
        mvc.perform(get(MESSAGES).header("X-User-Id", DLQ_OPERATOR).header("X-User-Role", "OPERATOR"))
                .andExpect(status().is4xxClientError());
        mvc.perform(as(get(MESSAGES + "?status=NOPE"), "OPERATOR")).andExpect(status().isBadRequest());
        act("not-a-uuid", "park", "OPERATOR", "").andExpect(status().isBadRequest());
        act(UUID.randomUUID().toString(), "park", "OPERATOR", "").andExpect(status().isNotFound());
    }

    /** A message no consumer accepts, straight to the queue; returns its dead letter id. */
    private String offContractMessage(String queue) {
        String eventId = UUID.randomUUID().toString();
        rabbit.send("", queue, MessageBuilder.withBody(("{\"eventId\":\"" + eventId
                + "\",\"eventType\":\"off.contract\"}").getBytes(StandardCharsets.UTF_8))
                .setContentType(MessageProperties.CONTENT_TYPE_JSON).build());
        return deadLetter(queue, eventId);
    }

    private String deadLetter(String queue, Object eventId) {
        String sql = "SELECT dead_letter_id FROM dead_letter WHERE queue = ? AND event_id = ?";
        await().atMost(Duration.ofSeconds(20)).until(() -> !jdbc.queryForList(sql, queue, eventId).isEmpty());
        return jdbc.queryForObject(sql, String.class, queue, eventId);
    }

    private ResultActions act(String id, String operation, String role, String extra) throws Exception {
        return mvc.perform(as(post(MESSAGES + "/" + id + "/" + operation), role)
                .header("Idempotency-Key", UUID.randomUUID()).contentType(APPLICATION_JSON)
                .content("{" + extra + "\"reason\":\"consumer fixed in release 12\"}"));
    }

    private static MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder request, String role) {
        return request.header("X-Gateway-Secret", "test-only-gateway-secret").header("X-User-Role", role)
                .header("X-User-Id", "OPERATOR".equals(role) ? DLQ_OPERATOR : DLQ_ADMIN);
    }

    private static Map<String, Object> staffLocked(String userId) {
        return Map.of("eventId", UUID.randomUUID().toString(), "eventType", "user.staff_account_changed",
                "eventVersion", 1, "occurredAt", "2026-11-29T12:00:00Z", "correlationId", UUID.randomUUID().toString(),
                "producer", "user-service", "aggregateId", userId,
                "payload", Map.of("userId", userId, "role", "OPERATOR", "action", "LOCKED", "actorUserId", DLQ_ADMIN,
                        "reason", "left the company", "occurredAt", "2026-11-29T12:00:00Z"));
    }
}
