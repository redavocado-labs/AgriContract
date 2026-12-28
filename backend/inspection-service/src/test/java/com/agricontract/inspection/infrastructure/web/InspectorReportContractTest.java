package com.agricontract.inspection.infrastructure.web;

import com.agricontract.inspection.application.port.InspectorReportQuery;
import com.agricontract.inspection.application.port.InspectorReportQuery.AssignmentReport;
import com.agricontract.inspection.application.port.TransactionRunner;
import com.agricontract.inspection.application.readmodel.MyInspectionReport;
import com.agricontract.inspection.application.usecase.ReadMyInspectionReport;
import com.agricontract.inspection.infrastructure.config.InspectionConfiguration;
import com.agricontract.inspection.infrastructure.security.SecurityContextLevel2Identity;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import com.networknt.schema.*;
import java.nio.file.Path;
import java.time.Instant;
import java.util.*;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(controllers = InspectorReportController.class, properties = {
        "gateway.internal-secret=report-test", "inspection.user-service.internal-secret=internal-test"})
@Import({InspectionConfiguration.class, SecurityContextLevel2Identity.class, ReadMyInspectionReport.class})
class InspectorReportContractTest {
    private static final String INSPECTOR = UUID.randomUUID().toString();
    private static final String COMMISSION = UUID.randomUUID().toString();
    private static final String PATH = "/api/v1/inspector/assignments/" + COMMISSION + "/report";
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @MockBean InspectorReportQuery reports;
    @MockBean TransactionRunner transactions;

    @BeforeEach void transactions() {
        when(transactions.inReadOnlyTransaction(any())).thenAnswer(call -> ((Supplier<?>) call.getArgument(0)).get());
    }

    private MockHttpServletRequestBuilder request(String path, String role) {
        return get(path).header("X-Gateway-Secret", "report-test")
                .header("X-User-Id", INSPECTOR).header("X-User-Role", role);
    }

    private MyInspectionReport report() {
        return new MyInspectionReport(COMMISSION, UUID.randomUUID().toString(),
                Instant.parse("2026-11-20T10:11:12.123Z"), Map.of("schemaVersion", 1,
                "actualQuantityKg", new java.math.BigDecimal("100.123"), "commodity", "COFFEE"));
    }

    @Test void readsOwnHistoricalReportWithExactFrozenShape() throws Exception {
        var expected = report();
        when(reports.find(COMMISSION, INSPECTOR)).thenReturn(Optional.of(new AssignmentReport(INSPECTOR, expected)));
        var response = mvc.perform(request(PATH, "INSPECTOR")).andExpect(status().isOk()).andReturn();
        var body = json.readTree(response.getResponse().getContentAsString());
        var api = new ObjectMapper(new YAMLFactory()).readTree(Path.of(System.getProperty("contracts.directory"),
                "events", "supplementary-services-api.yaml").toFile());
        var schema = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012).getSchema(
                api.path("components").path("schemas").path("MyInspectionReport"),
                SchemaValidatorsConfig.builder().formatAssertionsEnabled(true).build());
        assertThat(schema.validate(body)).isEmpty();
        assertThat(body).isEqualTo(json.readTree(json.writeValueAsString(expected)));
    }

    @ParameterizedTest @ValueSource(strings = {"BUYER", "SELLER", "ADMIN", "OPERATOR", "ARBITRATOR"})
    void deniesEveryOtherRoleBeforeReading(String role) throws Exception {
        mvc.perform(request(PATH, role)).andExpect(status().isForbidden());
        verifyNoInteractions(reports);
    }

    @Test void rejectsMissingGatewayAuthentication() throws Exception {
        mvc.perform(get(PATH)).andExpect(status().isUnauthorized());
        verifyNoInteractions(reports);
    }

    @Test void deniesOtherInspectorsEvenWhenTheyHaveNoReport() throws Exception {
        when(reports.find(COMMISSION, INSPECTOR)).thenReturn(Optional.of(new AssignmentReport(UUID.randomUUID().toString(), report())));
        mvc.perform(request(PATH, "INSPECTOR")).andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
        when(reports.find(COMMISSION, INSPECTOR)).thenReturn(Optional.of(new AssignmentReport(UUID.randomUUID().toString(), null)));
        mvc.perform(request(PATH, "INSPECTOR")).andExpect(status().isForbidden());
    }

    @Test void missingAssignmentAndMissingSubmissionAreNotFound() throws Exception {
        when(reports.find(COMMISSION, INSPECTOR)).thenReturn(Optional.empty());
        mvc.perform(request(PATH, "INSPECTOR")).andExpect(status().isNotFound());
        when(reports.find(COMMISSION, INSPECTOR)).thenReturn(Optional.of(new AssignmentReport(INSPECTOR, null)));
        mvc.perform(request(PATH, "INSPECTOR")).andExpect(status().isNotFound());
    }

    @ParameterizedTest @ValueSource(strings = {"invalid", "1-1-1-1-1"})
    void validatesCanonicalUuidBeforeQuery(String id) throws Exception {
        mvc.perform(request("/api/v1/inspector/assignments/" + id + "/report", "INSPECTOR"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(reports);
    }

    @Test void databaseFailureDoesNotLeakReportOrSqlDetails() throws Exception {
        when(reports.find(COMMISSION, INSPECTOR)).thenThrow(new IllegalStateException("private report SQL"));
        var response = mvc.perform(request(PATH, "INSPECTOR")).andExpect(status().isInternalServerError()).andReturn();
        assertThat(response.getResponse().getContentAsString()).doesNotContain("private report SQL");
    }
}
