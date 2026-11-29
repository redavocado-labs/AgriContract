package com.agricontract.bank.infrastructure.messaging;

import com.agricontract.bank.application.dto.LedgerCommand;
import com.agricontract.bank.application.usecase.ProcessLedgerCommandUseCase;
import com.agricontract.bank.domain.model.EntryType;
import com.agricontract.bank.domain.model.FundType;
import com.agricontract.bank.infrastructure.config.RabbitConfiguration;
import com.agricontract.bank.infrastructure.contract.FrozenSchemas;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageBuilder;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.containers.RabbitMQContainer;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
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

/**
 * The whole service on real MySQL (production migrations and grants) and RabbitMQ: verification matrix 1 and 6,
 * results checked against the frozen bank.lock_* schemas.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
class LedgerCommandFlowIntegrationTest {

    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0.42")
            .withDatabaseName("bank_db").withUsername("bank_migration")
            .withPassword("test-only-migration-password").withEnv("MYSQL_ROOT_HOST", "%");
    static final RabbitMQContainer RABBIT = new RabbitMQContainer("rabbitmq:3.13-management");
    static final String RESULTS = "test.bank-lock-results";
    static final ObjectMapper JSON = new ObjectMapper();

    static {
        MYSQL.start();
        RABBIT.start();
        try {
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
        registry.add("spring.datasource.url", MYSQL::getJdbcUrl);
        registry.add("spring.datasource.username", () -> "bank_runtime");
        registry.add("spring.datasource.password", () -> "test-only-runtime-password");
        registry.add("spring.flyway.user", MYSQL::getUsername);
        registry.add("spring.flyway.password", MYSQL::getPassword);
        registry.add("spring.rabbitmq.host", RABBIT::getHost);
        registry.add("spring.rabbitmq.port", RABBIT::getAmqpPort);
        registry.add("spring.rabbitmq.username", RABBIT::getAdminUsername);
        registry.add("spring.rabbitmq.password", RABBIT::getAdminPassword);
        registry.add("agricontract.eventing.outbox.poll-interval", () -> "PT0.2S");
        registry.add("bank.dlq-monitor.enabled", () -> "false");
        registry.add("service.internal-secret", () -> "test-only-internal-secret");
    }

    @Autowired RabbitTemplate rabbit;
    @Autowired AmqpAdmin admin;
    @Autowired JdbcTemplate jdbc;
    @Autowired ProcessLedgerCommandUseCase useCase;
    @SpyBean OutboxLedgerResultPublisher publisher;
    @SpyBean StructuringPatternConsumer structuringConsumer;

    @BeforeEach
    void bindResultQueue() {
        Queue results = new Queue(RESULTS, false, false, false);
        admin.declareQueue(results);
        admin.declareBinding(BindingBuilder.bind(results)
                .to(new TopicExchange(RabbitConfiguration.BANK_EXCHANGE)).with("bank.#"));
        admin.purgeQueue(RESULTS, false);
        admin.purgeQueue(RabbitConfiguration.LOCK_REQUEST_DLQ, false);
        admin.purgeQueue(RabbitConfiguration.SEIZE_REQUEST_QUEUE + ".dlq", false);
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

        Message dead = rabbit.receive(RabbitConfiguration.LOCK_REQUEST_DLQ, 10_000);
        assertThat(dead).isNotNull();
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
        admin.purgeQueue(RabbitConfiguration.STRUCTURING_PATTERN_DLQ, false);
        Map<String, Object> event = structuringPattern();
        Map<String, Object> payload = structuringPayload(event);
        payload.put("nearThresholdCount", "3");
        event.put("payload", payload);
        send(RabbitConfiguration.ANALYTICS_EXCHANGE, event);

        Message dead = rabbit.receive(RabbitConfiguration.STRUCTURING_PATTERN_DLQ, 10_000);
        assertThat(dead).isNotNull();
        assertThat(JSON.readTree(dead.getBody()).get("eventId").asText()).isEqualTo(event.get("eventId"));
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
}
