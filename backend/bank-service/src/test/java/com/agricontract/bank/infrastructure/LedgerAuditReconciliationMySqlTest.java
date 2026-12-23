package com.agricontract.bank.infrastructure;

import com.agricontract.bank.application.usecase.ReconcileLedgerWithAudit;
import com.agricontract.bank.infrastructure.client.InternalAuditClient;
import com.agricontract.bank.infrastructure.contract.FrozenSchemas;
import com.agricontract.bank.infrastructure.messaging.OutboxReconciliationAlertPublisher;
import com.agricontract.bank.infrastructure.persistence.JdbcReconciliationLedgerReader;
import com.agricontract.bank.infrastructure.persistence.SpringTransactionRunner;
import com.agricontract.bank.infrastructure.scheduling.LedgerAuditReconciliationJob;
import com.agricontract.eventing.EventEnvelopeCodec;
import com.agricontract.eventing.outbox.OutboxWriter;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.core.io.FileSystemResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.web.client.RestClient;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

@Testcontainers
@ExtendWith(OutputCaptureExtension.class)
class LedgerAuditReconciliationMySqlTest {
    @Container
    static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0.42")
            .withDatabaseName("bank_db").withUsername("bank_migration")
            .withPassword("test-only-migration-password").withEnv("MYSQL_ROOT_HOST", "%")
            .withUrlParam("connectionTimeZone", "UTC").withUrlParam("forceConnectionTimeZoneToSession", "true");

    private static final String CONTRACT = "00000000-0000-4000-8000-000000000001";
    private static final String OTHER_CONTRACT = "00000000-0000-4000-8000-000000000002";
    private static final String MILESTONE = id();
    private static final String RECORD = id();
    private static final String CANCELLED_MILESTONE = id();
    private static final String REMEDY_DECISION = id();
    private static final String SOURCE = id();
    private static final String ADMIN_EMAIL = "admin@example.com";
    private static final String INTERNAL_SECRET = "test-only-internal-secret";
    private static final Instant TO = Instant.parse("2026-11-29T05:00:00Z");
    private static final Duration WINDOW = Duration.ofDays(2);
    private static final Duration SETTLE_DELAY = Duration.ofHours(1);
    private static final Instant FROM = TO.minus(WINDOW);
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final AuditRequest LIST_REQUEST = new AuditRequest("GET",
            "sourceType=MILESTONE_EVENT&from=" + FROM + "&to=" + TO, INTERNAL_SECRET);

    private static JdbcTemplate admin;
    private static JdbcTemplate runtime;
    private static DriverManagerDataSource dataSource;

    private HttpServer server;
    private LedgerAuditReconciliationJob job;
    private final List<AuditRequest> requests = new CopyOnWriteArrayList<>();
    private List<String> auditedContracts = List.of(CONTRACT);
    private int listStatus = 200;

    @BeforeAll
    static void initializeDatabase() {
        Flyway.configure().dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword())
                .locations("classpath:db/migration").load().migrate();
        admin = new JdbcTemplate(new DriverManagerDataSource(MYSQL.getJdbcUrl(), "root", MYSQL.getPassword()));
        admin.execute("CREATE USER 'bank_runtime'@'%' IDENTIFIED BY 'test-only-runtime-password'");
        new ResourceDatabasePopulator(new FileSystemResource("ops/grants.sql")).execute(admin.getDataSource());
        dataSource = new DriverManagerDataSource(MYSQL.getJdbcUrl(), "bank_runtime", "test-only-runtime-password");
        runtime = new JdbcTemplate(dataSource);
    }

    @BeforeEach
    void seedLedger() {
        admin.update("DELETE FROM event_outbox");
        admin.update("DELETE FROM ledger_entry");
        addLeg(CONTRACT, MILESTONE, "RELEASE_TO_SELLER", "MILESTONE_PAYMENT", "70.00", FROM);
        addLeg(CONTRACT, MILESTONE, "REFUND_TO_BUYER", "MILESTONE_PAYMENT", "30.00", FROM.plusSeconds(10));
        addLeg(CONTRACT, null, "RELEASE_TO_SELLER", "SELLER_DEPOSIT", "500.00", FROM.plusSeconds(20));
        addLeg(OTHER_CONTRACT, MILESTONE, "RELEASE_TO_SELLER", "MILESTONE_PAYMENT", "900.00", TO);
    }

    @AfterEach
    void stopAuditServer() {
        if (server != null) {
            server.stop(0);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void matchingSettlementAndPenaltyLeaveLedgerAndOutboxAlone(boolean projected) throws IOException {
        addPenalty(REMEDY_DECISION, "4.00");
        addPenalty(id(), "21.00");
        JsonNode response = JSON.createArrayNode().add(settlement(projected).get(0)).add(penalty(projected));
        if (projected) {
            FrozenSchemas.assertApiSchema("AuditRecordList", response);
        }
        startAuditServer(response, false);
        var before = ledgerRows();

        job.run();

        assertThat(requests).containsExactly(LIST_REQUEST, expectedRequest(CONTRACT));
        assertThat(commands()).isEmpty();
        assertThat(ledgerRows()).containsExactlyElementsOf(before);
    }

    @Test
    void tamperedReleaseProducesOneContractValidAlertAcrossRuns(CapturedOutput output) throws IOException {
        startAuditServer(settlement(false), false);
        admin.update("""
                UPDATE ledger_entry SET amount = 68.00
                WHERE contract_id = ? AND milestone_id = ? AND entry_type = 'RELEASE_TO_SELLER'
                """, CONTRACT, MILESTONE);
        var before = ledgerRows();
        assertThat(runtime.queryForObject("SELECT CURRENT_USER()", String.class)).isEqualTo("bank_runtime@%");

        job.run();
        List<String> first = commands();
        assertThat(first).hasSize(1);
        JsonNode envelope = JSON.readTree(first.getFirst());
        FrozenSchemas.assertNotification("reconciliationMismatchRequested", envelope);
        JsonNode payload = envelope.path("payload");
        assertThat(payload.path("contractId").asText()).isEqualTo(CONTRACT);
        assertThat(payload.path("recipients").get(0).path("email").asText()).isEqualTo(ADMIN_EMAIL);
        assertThat(payload.path("recipients").get(0).path("role").asText()).isEqualTo("ADMIN");
        JsonNode summary = payload.path("mismatchSummary");
        assertThat(summary.path("milestoneId").asText()).isEqualTo(MILESTONE);
        assertThat(summary.path("auditRecordId").asText()).isEqualTo(RECORD);
        assertThat(summary.at("/legs/RELEASE_TO_SELLER/expected").asText()).isEqualTo("70.00");
        assertThat(summary.at("/legs/RELEASE_TO_SELLER/ledger").asText()).isEqualTo("68.00");
        assertThat(summary.at("/legs/REFUND_TO_BUYER/ledger").asText()).isEqualTo("30.00");
        assertThat(output).contains("ERROR", "event=ledger_audit_mismatch");

        job.run();

        assertThat(commands()).containsExactlyElementsOf(first);
        assertThat(ledgerRows()).containsExactlyElementsOf(before);
    }

    @Test
    void audit503AlertsAndAbortsRunWithoutChangingLedgerOrOutbox(CapturedOutput output) throws IOException {
        // The first contract has a mismatch, but the second audit request aborts the whole run.
        auditedContracts = List.of(CONTRACT, OTHER_CONTRACT);
        admin.update("UPDATE ledger_entry SET amount = 65.00 WHERE contract_id = ? AND entry_type = 'REFUND_TO_BUYER'",
                CONTRACT);
        var before = ledgerRows();
        startAuditServer(settlement(false), true);

        assertThatCode(job::run).doesNotThrowAnyException();

        assertThat(requests).containsExactly(LIST_REQUEST, expectedRequest(CONTRACT),
                expectedRequest(OTHER_CONTRACT));
        assertThat(output).contains("ERROR", "event=ledger_audit_reconciliation_unavailable reason=audit returned HTTP 503");
        assertThat(commands()).isEmpty();
        assertThat(ledgerRows()).containsExactlyElementsOf(before);
    }

    /** #1068: bank_db restored from a backup older than the settlement; the ledger has nothing of the contract left. */
    @Test
    void settledMilestoneMissingFromTheLedgerIsReported() throws IOException {
        admin.update("DELETE FROM ledger_entry WHERE contract_id = ?", CONTRACT);
        startAuditServer(settlement(false), false);

        job.run();

        List<String> alerts = commands();
        assertThat(alerts).hasSize(1);
        JsonNode envelope = JSON.readTree(alerts.getFirst());
        FrozenSchemas.assertNotification("reconciliationMismatchRequested", envelope);
        JsonNode legs = envelope.at("/payload/mismatchSummary/legs");
        assertThat(legs.at("/RELEASE_TO_SELLER/expected").asText()).isEqualTo("70.00");
        assertThat(legs.at("/RELEASE_TO_SELLER/ledger").asText()).isEqualTo("0.00");
        assertThat(legs.at("/REFUND_TO_BUYER/ledger").asText()).isEqualTo("0.00");
    }

    @Test
    void auditFailingOnTheContractListStopsTheRunWithoutAlerts(CapturedOutput output) throws IOException {
        listStatus = 503;
        startAuditServer(settlement(false), false);

        assertThatCode(job::run).doesNotThrowAnyException();

        assertThat(requests).containsExactly(LIST_REQUEST);
        assertThat(output).contains("ERROR", "event=ledger_audit_reconciliation_unavailable reason=audit returned HTTP 503");
        assertThat(commands()).isEmpty();
    }

    private void startAuditServer(JsonNode response, boolean failSecondContract) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/internal/v1/audit/records", exchange -> respond(exchange, response, failSecondContract));
        server.createContext("/internal/v1/audit/contract-ids", this::respondContractIds);
        server.start();
        // Every request below ends at TO, an hour before the run: what settled in between waits for the next run.
        Clock clock = Clock.fixed(TO.plus(SETTLE_DELAY), ZoneOffset.UTC);
        var client = new InternalAuditClient(RestClient.builder(), "http://127.0.0.1:" + server.getAddress().getPort(),
                INTERNAL_SECRET, Duration.ofSeconds(3));
        var ledger = new JdbcReconciliationLedgerReader(runtime);
        var notifications = new OutboxReconciliationAlertPublisher(
                new OutboxWriter(runtime, new EventEnvelopeCodec()),
                new SpringTransactionRunner(new DataSourceTransactionManager(dataSource)),
                clock, new SimpleMeterRegistry(), List.of(ADMIN_EMAIL));
        job = new LedgerAuditReconciliationJob(new ReconcileLedgerWithAudit(ledger, client, notifications), clock, WINDOW,
                SETTLE_DELAY);
    }

    private void respondContractIds(HttpExchange exchange) throws IOException {
        try (exchange) {
            requests.add(new AuditRequest(exchange.getRequestMethod(), exchange.getRequestURI().getQuery(),
                    exchange.getRequestHeaders().getFirst("X-Internal-Secret")));
            JsonNode ids = JSON.valueToTree(auditedContracts);
            FrozenSchemas.assertApiSchema("AuditedContractIds", ids);
            byte[] body = JSON.writeValueAsBytes(ids);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(listStatus, body.length);
            exchange.getResponseBody().write(body);
        }
    }

    private void respond(HttpExchange exchange, JsonNode response, boolean failSecondContract) throws IOException {
        try (exchange) {
            String query = exchange.getRequestURI().getQuery();
            requests.add(new AuditRequest(exchange.getRequestMethod(), query,
                    exchange.getRequestHeaders().getFirst("X-Internal-Secret")));
            if (failSecondContract && query.contains(OTHER_CONTRACT)) {
                exchange.sendResponseHeaders(503, -1);
                return;
            }
            byte[] body = JSON.writeValueAsBytes(response);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
        }
    }

    private static AuditRequest expectedRequest(String contractId) {
        return new AuditRequest("GET", "contractId=" + contractId + "&sourceType=MILESTONE_EVENT&from=" + FROM
                + "&to=" + TO, INTERNAL_SECRET);
    }

    private static JsonNode settlement(boolean projected) {
        ObjectNode record = auditRecord("milestone.settled", RECORD, SOURCE);
        ObjectNode content = record.putObject("content").put("contractId", CONTRACT).put("milestoneId", MILESTONE);
        if (projected) {
            content.put("settledAmount", "70.00").put("seizedAmount", "0.00");
            content.putArray("releaseLegs").add(leg("RELEASE_TO_SELLER", "70.00"));
            content.putArray("refundLegs").add(leg("REFUND_TO_BUYER", "30.00"));
        } else {
            content.put("lockedAmount", "100.00").put("actualAmount", "70.00");
        }
        return JSON.createArrayNode().add(record);
    }

    private static ObjectNode penalty(boolean projected) {
        ObjectNode record = auditRecord("milestone.cancelled_with_penalty", id(), id());
        ObjectNode content = record.putObject("content").put("contractId", CONTRACT).put("milestoneId", CANCELLED_MILESTONE);
        if (projected) {
            content.put("settledAmount", "0.00").put("seizedAmount", "4.00");
            content.putArray("releaseLegs").add(leg("CONTRACTUAL_PENALTY", "4.00")
                    .put("remedyDecisionId", REMEDY_DECISION).put("remedyLegId", id()));
            content.putArray("refundLegs");
        } else {
            content.put("penaltyAmount", "4.00").put("remedyDecisionId", REMEDY_DECISION);
        }
        return record;
    }

    private static ObjectNode auditRecord(String eventType, String recordId, String sourceEventId) {
        return JSON.createObjectNode().put("recordId", recordId).put("subjectId", CONTRACT)
                .put("subjectType", "CONTRACT").put("sourceType", "MILESTONE_EVENT")
                .put("sourceEventType", eventType).put("sourceEventId", sourceEventId)
                .putNull("correlationId").putNull("causationId").put("recordHash", "a".repeat(64))
                .put("createdAt", FROM.plusSeconds(5).toString());
    }

    private static ObjectNode leg(String type, String amount) {
        return JSON.createObjectNode().put("entryType", type).put("fundType", "MILESTONE_PAYMENT")
                .put("sourceEventId", id()).put("amount", amount).putNull("remedyDecisionId").putNull("remedyLegId");
    }

    private static List<Map<String, Object>> ledgerRows() {
        return runtime.queryForList("SELECT * FROM ledger_entry ORDER BY entry_id");
    }

    private static List<String> commands() {
        return runtime.queryForList("SELECT envelope FROM event_outbox ORDER BY id", String.class);
    }

    private static void addLeg(String contractId, String milestoneId, String type, String fund, String amount, Instant at) {
        admin.update("""
                INSERT INTO ledger_entry
                    (entry_id, source_event_id, contract_id, milestone_id, user_id, entry_type, fund_type, amount, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, id(), id(), contractId, milestoneId, id(), type, fund, amount, Timestamp.from(at));
    }

    private static void addPenalty(String decisionId, String amount) {
        admin.update("""
                INSERT INTO ledger_entry
                    (entry_id, source_event_id, contract_id, milestone_id, user_id, entry_type, fund_type,
                     remedy_decision_id, remedy_leg_id, amount, created_at)
                VALUES (?, ?, ?, ?, ?, 'CONTRACTUAL_PENALTY', 'MILESTONE_PAYMENT', ?, ?, ?, ?)
                """, id(), id(), CONTRACT, CANCELLED_MILESTONE, id(), decisionId, id(), amount, Timestamp.from(FROM));
    }

    private static String id() {
        return UUID.randomUUID().toString();
    }

    private record AuditRequest(String method, String query, String internalSecret) {
    }
}
