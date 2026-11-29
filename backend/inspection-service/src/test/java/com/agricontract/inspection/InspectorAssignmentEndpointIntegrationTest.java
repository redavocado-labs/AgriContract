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
    @MockBean InspectorEligibilityPort users;
    private final ObjectMapper json = new ObjectMapper();

    @BeforeEach void setup() {
        jdbc.update("DELETE FROM inspection_report");
        jdbc.update("DELETE FROM level1_5_inspection_assignment");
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
                    "commissionId", "contractId", "milestoneId", "assignedAt", "reportDueAt", "endedAt", "status");
        }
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
