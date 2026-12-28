package com.agricontract.inspection;

import com.agricontract.calendar.VietnamBusinessDays;
import com.agricontract.inspection.application.exception.EligibilityUnavailableException;
import com.agricontract.inspection.application.port.InspectorEligibilityPort;
import com.agricontract.inspection.application.port.TransactionRunner;
import com.agricontract.inspection.domain.model.InspectorEligibility;
import com.agricontract.inspection.domain.repository.AssignmentLifecycleRepository;
import com.agricontract.inspection.infrastructure.persistence.JdbcAssignmentDeclineReceipts;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.Timestamp;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {"SERVICE_INTERNAL_SECRET=test", "GATEWAY_INTERNAL_SECRET=test-gateway",
        "VIETNAM_HOLIDAYS=2026-01-01", "inspection.assignment.scheduler-enabled=false",
        "inspection.dlq-monitor.enabled=false", "spring.rabbitmq.listener.simple.auto-startup=false",
        "management.health.rabbit.enabled=false", "agricontract.eventing.outbox.enabled=false"})
@AutoConfigureMockMvc @Testcontainers @DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class DeclineInspectionAssignmentIntegrationTest {
    @Container static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0.42");
    @DynamicPropertySource static void database(DynamicPropertyRegistry p) {
        p.add("spring.datasource.url", () -> MYSQL.getJdbcUrl() + (MYSQL.getJdbcUrl().contains("?") ? "&" : "?")
                + "connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true");
        p.add("spring.datasource.username", MYSQL::getUsername); p.add("spring.datasource.password", MYSQL::getPassword);
    }
    private static final Instant NOW = Instant.parse("2026-12-22T03:00:00.123456Z");
    private static final String PATH = "/api/v1/inspector/assignments/";
    private final String inspector = id();
    private final AtomicReference<Instant> at = new AtomicReference<>(NOW);
    private final ObjectMapper json = new ObjectMapper();
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired TransactionRunner transactions;
    @Autowired AssignmentLifecycleRepository assignments;
    @Autowired VietnamBusinessDays calendar;
    @MockBean InspectorEligibilityPort users;
    @MockBean Clock clock;
    @SpyBean JdbcAssignmentDeclineReceipts receipts;

    @BeforeEach void setup() {
        for (String table : List.of("event_outbox", "level1_5_assignment_decline_receipt", "inspection_report",
                "level1_5_report_file", "level1_5_inspection_assignment", "level1_5_assignment_waiting", "inspection_request_snapshot"))
            jdbc.update("DELETE FROM " + table);
        when(clock.instant()).thenAnswer(call -> at.get());
        when(clock.getZone()).thenReturn(ZoneOffset.UTC);
        when(users.loadEligibleInspectors()).thenReturn(List.of());
        when(users.loadAssignmentRecipient(anyString())).thenAnswer(call -> {
            String who = call.getArgument(0);
            return new InspectorEligibilityPort.AssignmentRecipient("inspector@example.org", new InspectorEligibility(who, "INSPECTOR", "VERIFIED", null));
        });
    }

    @Test void declinesAndReassignsWithHistoryExclusionFreshDeadlinesSnapshotAndOutbox() throws Exception {
        var a = assignment(inspector, NOW.plusSeconds(10800));
        String previous = id(), replacement = id(), expired = id();
        insert(id(), previous, a.contract(), a.milestone(), NOW.minusSeconds(7200), NOW.minusSeconds(3600), NOW);
        String goods = """
                {"productName":"Coffee","milestoneIndex":1,"committedQuantityKg":100.125,"issueType":null,
                "warehouseLocation":null,"qualityLimits":{"type":"ROBUSTA","moisturePercent":12,
                "foreignMatterPercent":0,"blackBrokenBeansPercent":1}}
                """;
        jdbc.update("INSERT INTO inspection_request_snapshot VALUES (?,?,?,?,?)", a.contract(), a.milestone(), id(), id(), goods);
        when(users.loadEligibleInspectors()).thenReturn(List.of(candidate(inspector), candidate(previous),
                new InspectorEligibilityPort.EligibleInspector(expired, calendar.deadline(NOW, 2)), candidate(replacement)));
        String key = id();
        mvc.perform(request(a.commission(), key, "I cannot attend")).andExpect(status().isNoContent()).andExpect(content().string(""));
        assertThat(ended(a)).isEqualTo(NOW);
        var next = jdbc.queryForMap("SELECT * FROM level1_5_inspection_assignment WHERE contract_id=? AND ended_at IS NULL", a.contract());
        assertThat(next.get("inspector_id")).isEqualTo(replacement);
        assertThat(next.get("commission_id")).isNotEqualTo(a.commission());
        assertThat(((Timestamp) next.get("assigned_at")).toInstant()).isEqualTo(NOW);
        assertThat(((Timestamp) next.get("free_cancel_until")).toInstant()).isEqualTo(NOW.plusSeconds(14400));
        assertThat(((Timestamp) next.get("report_due_at")).toInstant()).isEqualTo(calendar.deadline(NOW, 2));
        assertThat(next.get("goods")).isEqualTo(goods);
        assertThat(count("level1_5_assignment_waiting")).isZero();
        assertThat(count("event_outbox")).isEqualTo(2);
        var event = json.readTree(jdbc.queryForObject("SELECT envelope FROM event_outbox WHERE event_type='inspection.level1_5_assigned'", String.class));
        assertThat(event.path("payload").path("commissionId").asText()).isEqualTo(next.get("commission_id"));
        assertThat(event.path("payload").path("freeCancelUntil").asText()).isEqualTo(NOW.plusSeconds(14400).toString());
        assertThat(jdbc.queryForObject("SELECT reason FROM level1_5_assignment_decline_receipt", String.class)).isEqualTo("I cannot attend");
        verify(users, never()).loadAssignmentRecipient(inspector);
        verify(users, never()).loadAssignmentRecipient(previous);
        verify(users, never()).loadAssignmentRecipient(expired);
        at.set(NOW.plusSeconds(86400));
        mvc.perform(request(a.commission(), key, "I cannot attend")).andExpect(status().isNoContent());
        assertThat(count("event_outbox")).isEqualTo(2);
        assertThat(count("level1_5_assignment_decline_receipt")).isEqualTo(1);
    }

    @Test void noReplacementCreatesD49WaitingAndDoesNotPickTheDeclinerAgain() throws Exception {
        var a = assignment(inspector, NOW.plusSeconds(1));
        when(users.loadEligibleInspectors()).thenReturn(List.of(candidate(inspector)));
        mvc.perform(request(a.commission(), id(), "Busy")).andExpect(status().isNoContent());
        assertThat(ended(a)).isEqualTo(NOW);
        assertThat(count("level1_5_inspection_assignment")).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT reason FROM level1_5_assignment_waiting", String.class)).isEqualTo("ALL_EXCLUDED");
        assertThat(count("event_outbox")).isEqualTo(1);
        verify(users, never()).loadAssignmentRecipient(anyString());
    }

    @ParameterizedTest @ValueSource(longs = {-1000, 0, 1000})
    void declineAndReadModelUseTheSameStrictPersistedDeadline(long nanos) throws Exception {
        var a = assignment(inspector, NOW);
        at.set(NOW.plusNanos(nanos));
        mvc.perform(auth(get("/api/v1/inspector/assignments"), "INSPECTOR", inspector))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].declineAllowed").value(nanos < 0));
        mvc.perform(request(a.commission(), id(), "Busy")).andExpect(status().is(nanos < 0 ? 204 : 409));
        assertThat(count("level1_5_assignment_decline_receipt")).isEqualTo(nanos < 0 ? 1 : 0);
        if (nanos >= 0) assertThat(ended(a)).isNull();
    }

    @Test void endedOrConfirmedAssignmentsCannotBeDeclined() throws Exception {
        var a = assignment(inspector, NOW.plusSeconds(3600));
        jdbc.update("UPDATE level1_5_inspection_assignment SET ended_at=? WHERE commission_id=?", Timestamp.from(NOW), a.commission());
        mvc.perform(request(a.commission(), id(), "Busy")).andExpect(status().isConflict());
        jdbc.update("UPDATE level1_5_inspection_assignment SET ended_at=NULL WHERE commission_id=?", a.commission());
        jdbc.update("""
                INSERT INTO inspection_report(report_id,l15_commission_id,contract_id,milestone_id,inspector_id,tier,status,content,
                normalized_result,report_file_hash,result_hash,report_hash,confirmed_at,created_at)
                VALUES (?,?,?,?,?,'LEVEL_1_5','CONFIRMED','{}','{}',?,?,?,?,?)
                """, id(), a.commission(), a.contract(), a.milestone(), inspector, "a".repeat(64), "b".repeat(64), "c".repeat(64),
                Timestamp.from(NOW), Timestamp.from(NOW));
        mvc.perform(request(a.commission(), id(), "Busy")).andExpect(status().isConflict());
        assertThat(count("level1_5_assignment_decline_receipt")).isZero();
        assertThat(count("event_outbox")).isZero();
    }

    @Test void requiresAuthenticationExactRoleOwnershipAndKnownCommission() throws Exception {
        var a = assignment(id(), NOW.plusSeconds(3600));
        mvc.perform(post(PATH + a.commission() + "/decline").header("Idempotency-Key", id()).contentType("application/json").content("{\"reason\":\"Busy\"}"))
                .andExpect(status().isUnauthorized());
        for (String role : List.of("ADMIN", "OPERATOR", "ARBITRATOR", "BUYER", "SELLER"))
            mvc.perform(auth(post(PATH + a.commission() + "/decline"), role, inspector).header("Idempotency-Key", id())
                    .contentType("application/json").content("{\"reason\":\"Busy\"}")).andExpect(status().isForbidden());
        mvc.perform(request(a.commission(), id(), "Busy")).andExpect(status().isForbidden());
        mvc.perform(request(id(), id(), "Busy")).andExpect(status().isNotFound());
        assertThat(ended(a)).isNull();
        assertThat(count("level1_5_assignment_decline_receipt")).isZero();
        verifyNoInteractions(users);
    }

    @Test void rejectsInvalidBodyIdsAndDuplicateHeadersAndAcceptsFiveHundredUnicodeCharacters() throws Exception {
        var a = assignment(inspector, NOW.plusSeconds(3600));
        for (String body : List.of("{}", "[]", "null", "{", "{\"reason\":null}", "{\"reason\":1}",
                "{\"reason\":\"\"}", "{\"reason\":\"Busy\",\"extra\":true}", "{\"reason\":\"Busy\",\"reason\":\"Other\"}", "{\"reason\":\"Busy\"} {}"))
            mvc.perform(auth(post(PATH + a.commission() + "/decline"), "INSPECTOR", inspector).header("Idempotency-Key", id())
                    .contentType("application/json").content(body)).andExpect(status().isBadRequest());
        mvc.perform(request("1-1-1-1-1", id(), "Busy")).andExpect(status().isBadRequest());
        mvc.perform(request(a.commission(), "1-1-1-1-1", "Busy")).andExpect(status().isBadRequest());
        mvc.perform(request(a.commission(), id(), "Busy").header("Idempotency-Key", id())).andExpect(status().isBadRequest());
        mvc.perform(auth(post(PATH + a.commission() + "/decline"), "INSPECTOR", inspector).contentType("application/json")
                .content("{\"reason\":\"Busy\"}")).andExpect(status().isBadRequest());
        mvc.perform(request(a.commission(), id(), "😀".repeat(501))).andExpect(status().isBadRequest());
        assertThat(count("level1_5_assignment_decline_receipt")).isZero();
        mvc.perform(request(a.commission(), id(), "😀".repeat(500))).andExpect(status().isNoContent());
    }

    @Test void sameKeyCannotChangeReasonOrCommissionAndIsScopedToCaller() throws Exception {
        var a = assignment(inspector, NOW.plusSeconds(3600));
        String key = id();
        mvc.perform(request(a.commission(), key, "Busy")).andExpect(status().isNoContent());
        mvc.perform(request(a.commission(), key, "Other")).andExpect(status().isConflict());
        var other = assignment(inspector, NOW.plusSeconds(3600));
        mvc.perform(request(other.commission(), key, "Busy")).andExpect(status().isConflict());
        assertThat(ended(other)).isNull();
        mvc.perform(request(a.commission().toUpperCase(Locale.ROOT), key.toUpperCase(Locale.ROOT), "Busy")).andExpect(status().isNoContent());
        mvc.perform(request(a.commission(), id(), "Busy")).andExpect(status().isConflict());
        String stranger = id();
        mvc.perform(auth(post(PATH + a.commission() + "/decline"), "INSPECTOR", stranger).header("Idempotency-Key", key)
                .contentType("application/json").content("{\"reason\":\"Busy\"}")).andExpect(status().isForbidden());
        assertThat(count("level1_5_assignment_decline_receipt")).isEqualTo(1);
        var theirs = assignment(stranger, NOW.plusSeconds(3600));
        mvc.perform(auth(post(PATH + theirs.commission() + "/decline"), "INSPECTOR", stranger).header("Idempotency-Key", key)
                .contentType("application/json").content("{\"reason\":\"Busy\"}")).andExpect(status().isNoContent());
        assertThat(count("level1_5_assignment_decline_receipt")).isEqualTo(2);
    }

    @Test void requestAndEmptySuccessMatchTheFrozenDeclineOperation() throws Exception {
        var openApi = new ObjectMapper(new com.fasterxml.jackson.dataformat.yaml.YAMLFactory()).readTree(java.nio.file.Path.of(
                System.getProperty("contracts.directory"), "events", "supplementary-services-api.yaml").toFile());
        var operation = openApi.path("paths").path("/api/v1/inspector/assignments/{commissionId}/decline").path("post");
        var schema = com.networknt.schema.JsonSchemaFactory.getInstance(com.networknt.schema.SpecVersion.VersionFlag.V202012)
                .getSchema(operation.path("requestBody").path("content").path("application/json").path("schema"));
        var body = json.valueToTree(Map.of("reason", "Busy"));
        assertThat(schema.validate(body)).isEmpty();
        assertThat(operation.path("responses").has("204")).isTrue();
        var a = assignment(inspector, NOW.plusSeconds(3600));
        mvc.perform(request(a.commission(), id(), body.path("reason").asText()))
                .andExpect(status().isNoContent()).andExpect(content().string(""));
    }

    @Test void dependencyFailureAndReceiptFailureRollBackAllWritesThenSameKeyCanRetry() throws Exception {
        var a = assignment(inspector, NOW.plusSeconds(3600));
        String key = id();
        when(users.loadEligibleInspectors()).thenThrow(new EligibilityUnavailableException()).thenReturn(List.of());
        mvc.perform(request(a.commission(), key, "Busy")).andExpect(status().isServiceUnavailable());
        assertRolledBack(a);
        doThrow(new IllegalStateException("receipt unavailable")).when(receiptSpy()).complete(inspector, key);
        mvc.perform(request(a.commission(), key, "Busy")).andExpect(status().isInternalServerError());
        assertRolledBack(a);
        doCallRealMethod().when(receiptSpy()).complete(inspector, key);
        mvc.perform(request(a.commission(), key, "Busy")).andExpect(status().isNoContent());
    }

    @Test void concurrentSameKeyReplaysAndDifferentKeysCannotDeclineTwice() throws Exception {
        var a = assignment(inspector, NOW.plusSeconds(3600));
        String key = id();
        assertThat(concurrent(a, key, key)).containsExactlyInAnyOrder(204, 204);
        assertThat(count("level1_5_assignment_decline_receipt")).isEqualTo(1);
        assertThat(count("event_outbox")).isEqualTo(1);
        var b = assignment(inspector, NOW.plusSeconds(3600));
        assertThat(concurrent(b, id(), id())).containsExactlyInAnyOrder(204, 409);
        assertThat(count("level1_5_assignment_decline_receipt")).isEqualTo(2);
        assertThat(count("event_outbox")).isEqualTo(2);
    }

    @Test void deadlineIsRecheckedAfterWaitingForTheMilestoneLock() throws Exception {
        var a = assignment(inspector, NOW.plusSeconds(1));
        String key = id();
        var held = new CountDownLatch(1); var release = new CountDownLatch(1); var claimed = new CountDownLatch(1);
        doAnswer(call -> { var receipt = call.callRealMethod(); claimed.countDown(); return receipt; })
                .when(receiptSpy()).claim(inspector, key, a.commission(), "Busy");
        try (var pool = Executors.newFixedThreadPool(2)) {
            var holder = pool.submit(() -> transactions.inReadCommittedTransaction(() -> {
                assignments.lock(a.contract(), a.milestone()); held.countDown(); await(release);
            }));
            assertThat(held.await(10, TimeUnit.SECONDS)).isTrue();
            var contender = pool.submit(() -> mvc.perform(request(a.commission(), key, "Busy")).andReturn().getResponse().getStatus());
            try {
                assertThat(claimed.await(10, TimeUnit.SECONDS)).isTrue();
                at.set(NOW.plusSeconds(1));
            } finally { release.countDown(); }
            holder.get(10, TimeUnit.SECONDS);
            assertThat(contender.get(10, TimeUnit.SECONDS)).isEqualTo(409);
        }
        assertRolledBack(a);
    }

    private List<Integer> concurrent(Assignment a, String firstKey, String secondKey) throws Exception {
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var first = pool.submit(() -> { await(start); return mvc.perform(request(a.commission(), firstKey, "Busy")).andReturn().getResponse().getStatus(); });
            var second = pool.submit(() -> { await(start); return mvc.perform(request(a.commission(), secondKey, "Busy")).andReturn().getResponse().getStatus(); });
            start.countDown();
            return List.of(first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS));
        }
    }
    private void assertRolledBack(Assignment a) {
        assertThat(ended(a)).isNull();
        assertThat(count("level1_5_assignment_decline_receipt")).isZero();
        assertThat(count("event_outbox")).isZero();
        assertThat(count("level1_5_assignment_waiting")).isZero();
    }
    private static void await(CountDownLatch latch) {
        try { if (!latch.await(10, TimeUnit.SECONDS)) throw new IllegalStateException("Timed out"); }
        catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); throw new IllegalStateException(interrupted); }
    }
    private MockHttpServletRequestBuilder request(String commission, String key, String reason) throws Exception {
        return auth(post(PATH + commission + "/decline"), "INSPECTOR", inspector).header("Idempotency-Key", key)
                .contentType("application/json").content(json.writeValueAsBytes(Map.of("reason", reason)));
    }
    private MockHttpServletRequestBuilder auth(MockHttpServletRequestBuilder request, String role, String actor) {
        return request.header("X-Gateway-Secret", "test-gateway").header("X-User-Role", role).header("X-User-Id", actor);
    }
    private record Assignment(String commission, String contract, String milestone) {}
    private Assignment assignment(String owner, Instant deadline) {
        var a = new Assignment(id(), id(), id());
        insert(a.commission(), owner, a.contract(), a.milestone(), NOW.minusSeconds(3600), null, deadline);
        return a;
    }
    private void insert(String commission, String owner, String contract, String milestone, Instant assigned, Instant ended, Instant deadline) {
        jdbc.update("""
                INSERT INTO level1_5_inspection_assignment(commission_id,contract_id,milestone_id,inspector_id,
                assigned_at,ended_at,assigned_by_service,report_due_business_days,report_due_at,free_cancel_until)
                VALUES (?,?,?,?,?,?,'contract-service',2,?,?)
                """, commission, contract, milestone, owner, Timestamp.from(assigned), ended == null ? null : Timestamp.from(ended),
                Timestamp.from(calendar.deadline(assigned, 2)), Timestamp.from(deadline));
    }
    private Instant ended(Assignment a) {
        var stamp = jdbc.queryForObject("SELECT ended_at FROM level1_5_inspection_assignment WHERE commission_id=?", Timestamp.class, a.commission());
        return stamp == null ? null : stamp.toInstant();
    }
    private int count(String table) { return jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class); }
    private static String id() { return UUID.randomUUID().toString(); }
    private static InspectorEligibilityPort.EligibleInspector candidate(String id) { return new InspectorEligibilityPort.EligibleInspector(id, null); }
    private JdbcAssignmentDeclineReceipts receiptSpy() { return org.springframework.test.util.AopTestUtils.getUltimateTargetObject(receipts); }
}
