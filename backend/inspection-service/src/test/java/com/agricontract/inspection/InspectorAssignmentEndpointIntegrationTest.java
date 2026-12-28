package com.agricontract.inspection;

import com.agricontract.inspection.application.exception.EligibilityUnavailableException;
import com.agricontract.inspection.application.port.InspectorEligibilityPort;
import com.agricontract.inspection.domain.model.InspectorEligibility;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.networknt.schema.JsonSchema;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SchemaValidatorsConfig;
import com.networknt.schema.SpecVersion;
import java.nio.file.Path;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {"SERVICE_INTERNAL_SECRET=test", "GATEWAY_INTERNAL_SECRET=test-gateway",
        "VIETNAM_HOLIDAYS=2026-01-01", "inspection.assignment.scheduler-enabled=false",
        "inspection.dlq-monitor.enabled=false", "spring.rabbitmq.listener.simple.auto-startup=false",
        "management.health.rabbit.enabled=false"})
@AutoConfigureMockMvc
@Testcontainers
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class InspectorAssignmentEndpointIntegrationTest {
    @Container static final MySQLContainer<?> MYSQL = new MySQLContainer<>("mysql:8.0.42");
    @DynamicPropertySource static void database(DynamicPropertyRegistry properties) {
        properties.add("spring.datasource.url", () -> MYSQL.getJdbcUrl()
                + (MYSQL.getJdbcUrl().contains("?") ? "&" : "?")
                + "connectionTimeZone=UTC&forceConnectionTimeZoneToSession=true");
        properties.add("spring.datasource.username", MYSQL::getUsername);
        properties.add("spring.datasource.password", MYSQL::getPassword);
    }

    private static final String PATH = "/api/v1/inspector/assignments";
    private static final Instant NOW = Instant.parse("2026-11-20T10:11:12.123456Z");
    private final String inspector = id();
    private final String otherInspector = id();
    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired com.agricontract.inspection.application.port.InspectionSnapshots snapshots;
    @Autowired com.agricontract.inspection.application.port.TransactionRunner transactions;
    @Autowired com.agricontract.inspection.application.usecase.HandleLevel15AssignmentCommand commands;
    @Autowired com.agricontract.inspection.application.usecase.ManageLevel15Assignments lifecycle;
    @MockBean InspectorEligibilityPort users;
    private final ObjectMapper json = new ObjectMapper();

    @BeforeEach void setup() {
        jdbc.update("DELETE FROM inspection_report");
        jdbc.update("DELETE FROM level1_5_report_file");
        jdbc.update("DELETE FROM level1_5_inspection_assignment");
        jdbc.update("DELETE FROM inspection_request_snapshot");
        when(users.load(inspector)).thenReturn(new InspectorEligibility(inspector, "INSPECTOR", "VERIFIED", null));
    }

    @Test void noAssignmentsReturnsHttp200EmptyArray() throws Exception {
        mvc.perform(authenticatedGet()).andExpect(status().isOk()).andExpect(jsonPath("$").isEmpty());
    }

    @Test void responseMatchesFrozenSchemaAndPreservesUtcPrecisionAndStatusPrecedence() throws Exception {
        String active = assignment(inspector, NOW, NOW.plusSeconds(86400), null);
        String submitted = assignment(inspector, NOW.minusSeconds(100), NOW.plusSeconds(100), NOW.plusSeconds(100));
        String cancelled = assignment(inspector, NOW.minusSeconds(200), NOW.plusSeconds(200), NOW);
        String expired = assignment(inspector, NOW.minusSeconds(300), NOW.minusSeconds(1), NOW);
        report(submitted);
        String body = mvc.perform(authenticatedGet()).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode rows = json.readTree(body);
        assertThat(rows.size()).isEqualTo(4);
        assertThat(rows.get(0).path("commissionId").asText()).isEqualTo(active);
        assertThat(rows.get(0).path("status").asText()).isEqualTo("PENDING");
        assertThat(rows.get(0).path("assignedAt").asText()).isEqualTo("2026-11-20T10:11:12.123456Z");
        assertThat(rows.get(0).get("endedAt").isNull()).isTrue();
        assertThat(rows.get(1).path("commissionId").asText()).isEqualTo(submitted);
        assertThat(rows.get(1).path("status").asText()).isEqualTo("SUBMITTED");
        assertThat(rows.get(2).path("commissionId").asText()).isEqualTo(cancelled);
        assertThat(rows.get(2).path("status").asText()).isEqualTo("CANCELLED");
        assertThat(rows.get(3).path("commissionId").asText()).isEqualTo(expired);
        assertThat(rows.get(3).path("status").asText()).isEqualTo("EXPIRED");

        JsonNode openApi = new ObjectMapper(new YAMLFactory()).readTree(Path.of(
                System.getProperty("contracts.directory"), "events", "supplementary-services-api.yaml").toFile());
        JsonSchema schema = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012).getSchema(
                openApi.path("components").path("schemas").path("InspectorAssignment"),
                SchemaValidatorsConfig.builder().formatAssertionsEnabled(true).build());
        for (JsonNode row : rows) {
            assertThat(schema.validate(row)).isEmpty();
            assertThat(row.properties()).extracting(entry -> entry.getKey()).containsExactlyInAnyOrder(
                    "commissionId", "contractId", "milestoneId", "assignedAt", "reportDueAt", "endedAt", "status", "declineAllowed");
        }
    }

    @Test void declineAllowedUsesPersistedDeadlineStrictlyAndNeverAllowsEndedAssignments() {
        String commission = assignment(inspector, NOW, NOW.plusSeconds(86400), null);
        var deadline = NOW.plusSeconds(3600);
        for (var at : java.util.List.of(deadline.minusNanos(1000), deadline, deadline.plusNanos(1000))) {
            var query = new com.agricontract.inspection.infrastructure.persistence.JdbcInspectorAssignmentQuery(
                    jdbc, java.time.Clock.fixed(at, java.time.ZoneOffset.UTC), json);
            assertThat(query.findForInspector(inspector).getFirst().declineAllowed()).isEqualTo(at.isBefore(deadline));
        }
        jdbc.update("UPDATE level1_5_inspection_assignment SET ended_at=? WHERE commission_id=?", Timestamp.from(NOW), commission);
        var query = new com.agricontract.inspection.infrastructure.persistence.JdbcInspectorAssignmentQuery(
                jdbc, java.time.Clock.fixed(NOW, java.time.ZoneOffset.UTC), json);
        assertThat(query.findForInspector(inspector).getFirst().declineAllowed()).isFalse();
    }

    @Test void signedSnapshotIsScopedToMilestoneSurvivesReassignmentAndOmitsMissingGoods() throws Exception {
        String contract = id(), milestone = id(), first = id(), second = id();
        assignment(first, inspector, contract, milestone, NOW.minusSeconds(10), NOW.plusSeconds(100), NOW);
        assignment(second, inspector, contract, milestone, NOW, NOW.plusSeconds(100), null);
        String missing = assignment(inspector, NOW.minusSeconds(20), NOW.plusSeconds(100), null);
        String snapshot = """
                {"productName":"Signed coffee","milestoneIndex":2,"committedQuantityKg":123.456789,
                "issueType":null,"warehouseLocation":null,"qualityLimits":{"type":"ROBUSTA",
                "moisturePercent":12.5,"foreignMatterPercent":0.25,"blackBrokenBeansPercent":1}}
                """;
        jdbc.update("UPDATE level1_5_inspection_assignment SET goods=?,buyer_organization_id=?,seller_organization_id=? WHERE contract_id=? AND milestone_id=?", snapshot, id(), id(), contract, milestone);
        var rows = json.readTree(mvc.perform(authenticatedGet()).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        JsonNode openApi = new ObjectMapper(new YAMLFactory()).readTree(Path.of(
                System.getProperty("contracts.directory"), "events", "supplementary-services-api.yaml").toFile());
        var schema = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012).getSchema(
                openApi.path("components").path("schemas").path("InspectorAssignment"));
        for (var row : rows) {
            assertThat(schema.validate(row)).isEmpty();
            if (row.path("commissionId").asText().equals(missing)) assertThat(row.has("goods")).isFalse();
            else assertThat(row.get("goods")).isEqualTo(json.readTree(snapshot));
            assertThat(row.has("buyerOrganizationId")).isFalse();
            assertThat(row.has("sellerOrganizationId")).isFalse();
        }
    }

    @Test void snapshotRetentionPreservesPrecisionAndRollsBackAtomically() {
        String contract = id(), milestone = id(), buyer = id(), seller = id();
        var goods = new com.agricontract.inspection.application.dto.InspectionGoods("Coffee", 1,
                new java.math.BigDecimal("100.123456789012345678901"), null, null,
                new com.agricontract.inspection.application.dto.InspectionGoods.QualityLimits("ROBUSTA",
                        java.math.BigDecimal.TEN, java.math.BigDecimal.ZERO, java.math.BigDecimal.ONE));
        var request = new com.agricontract.inspection.application.dto.Level15AssignmentRequestedCommand(
                contract, milestone, 2, null, UUID.randomUUID(), id(), "inspection.level1_5_requested", buyer, seller, goods);
        transactions.inTransaction(() -> { snapshots.retain(request); snapshots.retain(request); });
        var row = jdbc.queryForMap("SELECT * FROM inspection_request_snapshot WHERE contract_id=? AND milestone_id=?", contract, milestone);
        assertThat(row.get("buyer_organization_id")).isEqualTo(buyer);
        assertThat(row.get("seller_organization_id")).isEqualTo(seller);
        assertThat(row.get("goods")).isNotNull();
        assertThat(row.get("goods").toString()).contains("100.123456789012345678901");
        var rolledBack = new com.agricontract.inspection.application.dto.Level15AssignmentRequestedCommand(
                id(), id(), 2, null, UUID.randomUUID(), id(), "inspection.level1_5_requested", buyer, seller, goods);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> transactions.inTransaction((Runnable) () -> {
            snapshots.retain(rolledBack); throw new IllegalStateException("outbox failure");
        })).isInstanceOf(IllegalStateException.class);
        assertThat(count("inspection_request_snapshot")).isEqualTo(1);
    }

    @Test void requestSnapshotSurvivesWaitingAndIsFrozenOnEachCommission() {
        String contract = id(), milestone = id(), buyer = id(), seller = id();
        var quality = new com.agricontract.inspection.application.dto.InspectionGoods.QualityLimits("ROBUSTA",
                java.math.BigDecimal.TEN, java.math.BigDecimal.ZERO, java.math.BigDecimal.ONE);
        var goods = new com.agricontract.inspection.application.dto.InspectionGoods("First", 1,
                new java.math.BigDecimal("100.123456789012345678901"), "QUANTITY", null, quality);
        var request = new com.agricontract.inspection.application.dto.Level15AssignmentRequestedCommand(
                contract, milestone, 2, null, UUID.randomUUID(), id(), "inspection.level1_5_requested", buyer, seller, goods);
        when(users.loadEligibleInspectors()).thenThrow(new EligibilityUnavailableException()).thenReturn(java.util.List.of());
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> commands.requested(request))
                .isInstanceOf(EligibilityUnavailableException.class);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM inspection_request_snapshot WHERE contract_id=?", Integer.class, contract)).isZero();
        commands.requested(request);
        commands.requested(request);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM level1_5_inspection_assignment WHERE contract_id=?", Integer.class, contract)).isZero();
        when(users.loadEligibleInspectors()).thenReturn(java.util.List.of(new InspectorEligibilityPort.EligibleInspector(inspector, null)));
        when(users.loadInspectorEmail(inspector)).thenReturn("inspector@example.org");
        when(users.loadAssignmentRecipient(inspector)).thenReturn(new InspectorEligibilityPort.AssignmentRecipient("inspector@example.org", new InspectorEligibility(inspector, "INSPECTOR", "VERIFIED", null)));
        var key = new com.agricontract.inspection.domain.model.WaitingAssignment.Key(contract, milestone);
        lifecycle.retryWaiting(key);
        var first = jdbc.queryForMap("SELECT commission_id,goods,buyer_organization_id,seller_organization_id FROM level1_5_inspection_assignment WHERE contract_id=?", contract);
        assertThat(first.get("goods").toString()).contains("First", "100.123456789012345678901");
        assertThat(first.get("buyer_organization_id")).isEqualTo(buyer);
        assertThat(first.get("seller_organization_id")).isEqualTo(seller);
        // A duplicate source event cannot overwrite the frozen commission.
        commands.requested(request);
        when(users.loadEligibleInspectors()).thenReturn(java.util.List.of(new InspectorEligibilityPort.EligibleInspector(inspector, null), new InspectorEligibilityPort.EligibleInspector(otherInspector, null)));
        when(users.loadInspectorEmail(otherInspector)).thenReturn("other@example.org");
        when(users.loadAssignmentRecipient(otherInspector)).thenReturn(new InspectorEligibilityPort.AssignmentRecipient("other@example.org", new InspectorEligibility(otherInspector, "INSPECTOR", "VERIFIED", null)));
        jdbc.update("UPDATE level1_5_inspection_assignment SET report_due_at=assigned_at WHERE commission_id=?", first.get("commission_id"));
        lifecycle.timeout(first.get("commission_id").toString());
        var replacement = jdbc.queryForMap("SELECT inspector_id,goods,buyer_organization_id FROM level1_5_inspection_assignment WHERE contract_id=? AND ended_at IS NULL", contract);
        assertThat(replacement.get("inspector_id")).isEqualTo(otherInspector);
        assertThat(replacement.get("goods")).isEqualTo(first.get("goods"));
        assertThat(replacement.get("buyer_organization_id")).isEqualTo(buyer);
        lifecycle.cancel(contract, milestone, Instant.now(), id(), id());
        String nextInspector = id();
        when(users.loadEligibleInspectors()).thenReturn(java.util.List.of(new InspectorEligibilityPort.EligibleInspector(nextInspector, null)));
        when(users.loadInspectorEmail(nextInspector)).thenReturn("next@example.org");
        when(users.loadAssignmentRecipient(nextInspector)).thenReturn(new InspectorEligibilityPort.AssignmentRecipient("next@example.org", new InspectorEligibility(nextInspector, "INSPECTOR", "VERIFIED", null)));
        commands.requested(new com.agricontract.inspection.application.dto.Level15AssignmentRequestedCommand(
                contract, milestone, 2, null, UUID.randomUUID(), id(), "inspection.level1_5_requested"));
        var current = jdbc.queryForMap("SELECT goods,buyer_organization_id,seller_organization_id FROM level1_5_inspection_assignment WHERE contract_id=? AND ended_at IS NULL", contract);
        assertThat(current.get("goods")).isNull();
        assertThat(current.get("buyer_organization_id")).isNull();
        assertThat(current.get("seller_organization_id")).isNull();
        assertThat(jdbc.queryForObject("SELECT goods FROM level1_5_inspection_assignment WHERE commission_id=?", String.class, first.get("commission_id"))).isEqualTo(first.get("goods"));
    }

    @Test void identityHeadersAndClientInspectorIdCannotEscapeAuthenticatedScope() throws Exception {
        assignment(otherInspector, NOW.plusSeconds(1), NOW.plusSeconds(86401), null);
        String own = assignment(inspector, NOW, NOW.plusSeconds(86400), null);
        mvc.perform(authenticatedGet().header("X-Acting-User-Id", otherInspector)
                        .queryParam("inspectorId", otherInspector)
                        .contentType("application/json").content("{\"inspectorId\":\"" + otherInspector + "\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$[0].commissionId").value(own))
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test void equalAssignmentTimesUseCommissionIdAsDeterministicTieBreak() throws Exception {
        assignment("00000000-0000-0000-0000-000000000001", inspector, id(), id(), NOW, NOW.plusSeconds(86400), null);
        assignment("00000000-0000-0000-0000-000000000002", inspector, id(), id(), NOW, NOW.plusSeconds(86400), null);
        mvc.perform(authenticatedGet()).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].commissionId").value("00000000-0000-0000-0000-000000000002"))
                .andExpect(jsonPath("$[1].commissionId").value("00000000-0000-0000-0000-000000000001"));
    }

    @Test void getDoesNotWriteAssignmentsOrReports() throws Exception {
        assignment(inspector, NOW, NOW.plusSeconds(86400), null);
        int assignmentsBefore = count("level1_5_inspection_assignment");
        int reportsBefore = count("inspection_report");
        mvc.perform(authenticatedGet()).andExpect(status().isOk());
        assertThat(count("level1_5_inspection_assignment")).isEqualTo(assignmentsBefore);
        assertThat(count("inspection_report")).isEqualTo(reportsBefore);
    }

    @Test void missingAndInvalidGatewayAuthenticationReturn401() throws Exception {
        mvc.perform(get(PATH)).andExpect(status().isUnauthorized());
        mvc.perform(get(PATH).header("Authorization", "Bearer expired-or-invalid-token"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get(PATH).header("X-User-Id", inspector).header("X-User-Role", "INSPECTOR")
                        .header("X-Gateway-Secret", "forged-secret"))
                .andExpect(status().isUnauthorized());
        mvc.perform(authenticatedGet().header("X-User-Id", otherInspector))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(users);
    }

    @ParameterizedTest
    @ValueSource(strings = {"OPERATOR", "ARBITRATOR", "ADMIN", "BUYER", "SELLER"})
    void everyNonInspectorRoleIsForbidden(String role) throws Exception {
        mvc.perform(get(PATH).header("X-User-Id", inspector).header("X-User-Role", role)
                        .header("X-Gateway-Secret", "test-gateway"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(users);
    }

    @Test void expiredInspectorCanReadOnlyOwnAssignmentHistory() throws Exception {
        when(users.load(inspector)).thenReturn(new InspectorEligibility(inspector, "INSPECTOR", "VERIFIED",
                Instant.parse("2020-01-01T00:00:00Z")));
        assignment(otherInspector, NOW.plusSeconds(1), NOW.plusSeconds(86401), null);
        String own = assignment(inspector, NOW, NOW.plusSeconds(86400), NOW.plusSeconds(3600));
        mvc.perform(authenticatedGet()).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].commissionId").value(own))
                .andExpect(jsonPath("$[0].status").value("CANCELLED"));
        verifyNoInteractions(users);
    }

    @Test void unavailableUserServiceDoesNotBlockOwnAssignmentHistory() throws Exception {
        when(users.load(inspector)).thenThrow(new EligibilityUnavailableException());
        assignment(otherInspector, NOW.plusSeconds(1), NOW.plusSeconds(86401), null);
        String own = assignment(inspector, NOW, NOW.plusSeconds(86400), null);
        mvc.perform(authenticatedGet()).andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].commissionId").value(own));
        verifyNoInteractions(users);
    }

    @ParameterizedTest
    @ValueSource(strings = {"EXPIRED", "REJECTED"})
    void ineligibleInspectorCannotAuthorizeEitherWriteEndpoint(String reason) throws Exception {
        when(users.load(inspector)).thenReturn(new InspectorEligibility(inspector, "INSPECTOR",
                "REJECTED".equals(reason) ? "REJECTED" : "VERIFIED",
                "EXPIRED".equals(reason) ? Instant.parse("2020-01-01T00:00:00Z") : null));
        String contract = id();
        String milestone = id();
        Instant now = Instant.now();
        assignment(id(), inspector, contract, milestone, now.minusSeconds(60), now.plusSeconds(86400), null);
        assertNeitherWriteEndpointIsAuthorized(contract, milestone);
    }

    @Test void endedAssignmentRemainsVisibleButCannotAuthorizeEitherWriteEndpoint() throws Exception {
        String contract = id();
        String milestone = id();
        String commission = id();
        assignment(commission, inspector, contract, milestone, NOW, NOW.plusSeconds(86400), NOW.plusSeconds(3600));
        mvc.perform(authenticatedGet()).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].commissionId").value(commission))
                .andExpect(jsonPath("$[0].status").value("CANCELLED"));
        assertNeitherWriteEndpointIsAuthorized(contract, milestone);
    }

    @Test void ownReportReadUsesPersistedBindingAndDoesNotExposeAnotherAssignment() throws Exception {
        String own = assignment(inspector, NOW.minusSeconds(100), NOW.plusSeconds(100), NOW);
        String foreign = assignment(otherInspector, NOW.minusSeconds(100), NOW.plusSeconds(100), NOW);
        String pending = assignment(inspector, NOW, NOW.plusSeconds(86400), null);
        report(own);
        report(foreign);
        String file = id();
        jdbc.update("INSERT INTO level1_5_report_file(file_id,commission_id,uploaded_at) VALUES (?,?,?)", file, own, Timestamp.from(NOW));
        String result = """
                {"resultSchemaVersion":"1.0","measuredQuantityKg":100.123,"acceptedQuantityKg":99.123,
                 "measurementStatus":"COMPLETE","actualQualityMetrics":{"commodity":"COFFEE","type":"ROBUSTA",
                 "moisturePercent":12.34,"foreignMatterPercent":0,"blackBrokenBeansPercent":0},
                 "determinedAt":"2026-11-20T10:00:00.000Z"}
                """;
        jdbc.update("UPDATE inspection_report SET report_file_id=?,normalized_result=? WHERE l15_commission_id=?", file, result, own);
        var response = mvc.perform(reportGet(own)).andExpect(status().isOk())
                .andExpect(jsonPath("$.reportFileId").value(file)).andReturn();
        assertThat(json.readTree(response.getResponse().getContentAsString()).path("normalizedResult")).isEqualTo(json.readTree(result));
        // The foreign legacy row must be denied before its report is materialized.
        mvc.perform(reportGet(foreign)).andExpect(status().isForbidden());
        mvc.perform(reportGet(pending)).andExpect(status().isNotFound());
        mvc.perform(reportGet(id())).andExpect(status().isNotFound());
        verifyNoInteractions(users);
    }

    @Test void staffListFiltersDerivedStatesOrdersOverdueFirstAndPaginates() throws Exception {
        String overdue = assignment(inspector, NOW.minusSeconds(300), NOW.minusSeconds(100), null);
        String expired = assignment(inspector, NOW.minusSeconds(400), NOW.minusSeconds(200), NOW);
        String cancelled = assignment(otherInspector, NOW.minusSeconds(400), NOW.plusSeconds(100), NOW);
        String submitted = assignment(inspector, NOW.minusSeconds(400), NOW.plusSeconds(100), NOW);
        report(submitted);
        when(users.loadInspectorOrganizationName(inspector)).thenReturn("Inspection organisation");
        when(users.loadInspectorOrganizationName(otherInspector)).thenReturn(null);
        mvc.perform(staffGet("?size=1")).andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].commissionId").value(overdue))
                .andExpect(jsonPath("$.content[0].inspectorOrgName").value("Inspection organisation"))
                .andExpect(jsonPath("$.totalElements").value(4)).andExpect(jsonPath("$.totalPages").value(4));
        for (var entry : java.util.Map.of("PENDING", overdue, "EXPIRED", expired, "CANCELLED", cancelled, "SUBMITTED", submitted).entrySet()) {
            mvc.perform(staffGet("?status=" + entry.getKey())).andExpect(status().isOk())
                    .andExpect(jsonPath("$.content[0].commissionId").value(entry.getValue()))
                    .andExpect(jsonPath("$.totalElements").value(1));
        }
        mvc.perform(staffGet("?page=2&size=2")).andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isEmpty()).andExpect(jsonPath("$.totalElements").value(4));
    }

    private MockHttpServletRequestBuilder reportGet(String commission) {
        return get(PATH + "/" + commission + "/report").header("X-Gateway-Secret", "test-gateway")
                .header("X-User-Id", inspector).header("X-User-Role", "INSPECTOR");
    }

    private MockHttpServletRequestBuilder staffGet(String query) {
        return get("/api/v1/admin/inspections/assignments" + query).header("X-Gateway-Secret", "test-gateway")
                .header("X-User-Id", id()).header("X-User-Role", "OPERATOR");
    }

    private void assertNeitherWriteEndpointIsAuthorized(String contract, String milestone) throws Exception {
        String base = "/api/v1/inspections/" + contract + "/milestones/" + milestone;
        mvc.perform(post(base + "/report-files").header("X-Gateway-Secret", "test-gateway")
                        .header("X-User-Id", inspector).header("X-User-Role", "INSPECTOR")
                        .header("Idempotency-Key", "historical-upload").header("Content-Length", "3")
                        .contentType("application/pdf").content(new byte[]{1, 2, 3}))
                .andExpect(status().isForbidden());
        String body = """
                {"reportFileId":"%s","normalizedResult":{"resultSchemaVersion":"1.0",
                "measuredQuantityKg":10,"acceptedQuantityKg":9,"measurementStatus":"COMPLETE",
                "actualQualityMetrics":{"commodity":"COFFEE","type":"ROBUSTA","moisturePercent":12,
                "foreignMatterPercent":0,"blackBrokenBeansPercent":0},"determinedAt":"2026-10-25T02:59:00.000Z"}}
                """.formatted(id());
        mvc.perform(post(base + "/reports").header("X-Gateway-Secret", "test-gateway")
                        .header("X-User-Id", inspector).header("X-User-Role", "INSPECTOR")
                        .header("X-User-Auth-Time", Long.toString(Instant.now().getEpochSecond()))
                        .header("Idempotency-Key", "historical-submit")
                        .contentType("application/json").content(body))
                .andExpect(status().isForbidden());
        assertThat(count("inspection_report")).isZero();
    }

    private MockHttpServletRequestBuilder authenticatedGet() {
        return get(PATH).header("X-Gateway-Secret", "test-gateway")
                .header("X-User-Id", inspector).header("X-User-Role", "INSPECTOR");
    }

    private String assignment(String owner, Instant assigned, Instant due, Instant ended) {
        String commission = id();
        assignment(commission, owner, id(), id(), assigned, due, ended);
        return commission;
    }

    private void assignment(String commission, String owner, String contract, String milestone,
                            Instant assigned, Instant due, Instant ended) {
        jdbc.update("""
                INSERT INTO level1_5_inspection_assignment
                (commission_id,contract_id,milestone_id,inspector_id,assigned_at,ended_at,
                 assigned_by_service,report_due_business_days,report_due_at,free_cancel_until)
                VALUES (?,?,?,?,?,?,'test',1,?,?)
                """, commission, contract, milestone, owner, Timestamp.from(assigned),
                ended == null ? null : Timestamp.from(ended), Timestamp.from(due),
                Timestamp.from(assigned.plusSeconds(3600)));
    }

    private void report(String commission) {
        var assignment = jdbc.queryForMap("SELECT contract_id,milestone_id,inspector_id FROM level1_5_inspection_assignment WHERE commission_id=?", commission);
        jdbc.update("""
                INSERT INTO inspection_report
                (report_id,l15_commission_id,contract_id,milestone_id,inspector_id,tier,status,content,
                 normalized_result,report_file_hash,result_hash,report_hash,confirmed_at,created_at)
                VALUES (?,?,?,?,?,'LEVEL_1_5','CONFIRMED','{}','{}',?,?,?,?,?)
                """, id(), commission, assignment.get("contract_id"), assignment.get("milestone_id"),
                assignment.get("inspector_id"), "a".repeat(64), "b".repeat(64), "c".repeat(64),
                Timestamp.from(NOW.minusSeconds(1)), Timestamp.from(NOW));
    }

    private int count(String table) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
    }

    private static String id() { return UUID.randomUUID().toString(); }
}
