package com.agricontract.inspection.infrastructure.web;

import com.agricontract.inspection.application.port.*;
import com.agricontract.inspection.application.readmodel.InspectorAssignment.Status;
import com.agricontract.inspection.application.usecase.ListStaffInspectionAssignments;
import com.agricontract.inspection.application.exception.EligibilityUnavailableException;
import com.agricontract.inspection.infrastructure.config.InspectionConfiguration;
import com.agricontract.inspection.infrastructure.security.SecurityContextLevel2Identity;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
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
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(controllers = StaffInspectionController.class, properties = {
        "gateway.internal-secret=staff-test", "inspection.user-service.internal-secret=internal-test"})
@Import({InspectionConfiguration.class, SecurityContextLevel2Identity.class, ListStaffInspectionAssignments.class})
class StaffInspectionContractTest {
    private static final String PATH = "/api/v1/admin/inspections/assignments";
    private static final String INSPECTOR = UUID.randomUUID().toString();
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @MockBean StaffAssignmentQuery assignments;
    @MockBean InspectorEligibilityPort inspectors;
    @MockBean TransactionRunner transactions;
    private boolean inTransaction;

    @BeforeEach void transactions() {
        when(transactions.inReadOnlyTransaction(any())).thenAnswer(call -> {
            inTransaction = true;
            try { return ((Supplier<?>) call.getArgument(0)).get(); }
            finally { inTransaction = false; }
        });
    }
    private MockHttpServletRequestBuilder request(String suffix, String role) {
        return get(PATH + suffix).header("X-Gateway-Secret", "staff-test")
                .header("X-User-Id", UUID.randomUUID()).header("X-User-Role", role);
    }
    private StaffAssignmentQuery.Assignment row() {
        return row(INSPECTOR);
    }
    private StaffAssignmentQuery.Assignment row(String inspector) {
        return new StaffAssignmentQuery.Assignment(UUID.randomUUID().toString(), UUID.randomUUID().toString(),
                UUID.randomUUID().toString(), inspector, Instant.parse("2026-11-20T00:00:00Z"),
                Instant.parse("2026-11-21T00:00:00Z"), Status.PENDING);
    }

    @Test void filteredPageMatchesFrozenContractAndResolvesEachProfileOnceOutsideTransaction() throws Exception {
        when(assignments.list(eq("PENDING"), eq(1), eq(2), any())).thenReturn(new StaffAssignmentQuery.Page(List.of(row(), row()), 5));
        when(inspectors.loadInspectorOrganizationName(INSPECTOR)).thenAnswer(call -> {
            assertThat(inTransaction).isFalse();
            return "Authoritative inspection organisation";
        });
        var response = mvc.perform(request("?status=PENDING&page=1&size=2", "OPERATOR"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalPages").value(3))
                .andExpect(jsonPath("$.content[0].inspectorOrgName").value("Authoritative inspection organisation"))
                .andReturn();
        var api = new ObjectMapper(new YAMLFactory()).readTree(Path.of(System.getProperty("contracts.directory"),
                "events", "supplementary-services-api.yaml").toFile());
        ObjectNode schemaNode = api.path("paths").path(PATH).path("get").path("responses").path("200")
                .path("content").path("application/json").path("schema").deepCopy();
        schemaNode.set("components", api.path("components"));
        var schema = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012).getSchema(schemaNode,
                SchemaValidatorsConfig.builder().formatAssertionsEnabled(true).build());
        assertThat(schema.validate(json.readTree(response.getResponse().getContentAsString()))).isEmpty();
        verify(inspectors).loadInspectorOrganizationName(INSPECTOR);
    }

    @Test void emptyAndOutOfRangePagesReturnEmptyContentWithRealCounts() throws Exception {
        when(assignments.list(isNull(), eq(0), eq(20), any())).thenReturn(new StaffAssignmentQuery.Page(List.of(), 0));
        mvc.perform(request("", "OPERATOR")).andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isEmpty()).andExpect(jsonPath("$.totalPages").value(0));
        when(assignments.list(isNull(), eq(100), eq(20), any())).thenReturn(new StaffAssignmentQuery.Page(List.of(), 21));
        mvc.perform(request("?page=100", "OPERATOR")).andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isEmpty()).andExpect(jsonPath("$.totalElements").value(21));
        verifyNoInteractions(inspectors);
    }

    @Test void authoritativeNullIsPreserved() throws Exception {
        when(assignments.list(isNull(), eq(0), eq(20), any())).thenReturn(new StaffAssignmentQuery.Page(List.of(row()), 1));
        when(inspectors.loadInspectorOrganizationName(INSPECTOR)).thenReturn(null);
        var response = mvc.perform(request("", "OPERATOR")).andExpect(status().isOk()).andReturn();
        assertThat(json.readTree(response.getResponse().getContentAsString()).path("content").get(0).get("inspectorOrgName").isNull()).isTrue();
    }

    @Test void profileFailureKeepsAllRowsAndPaginationWithoutFurtherLookups() throws Exception {
        String failed = UUID.randomUUID().toString(), later = UUID.randomUUID().toString();
        var first = row(INSPECTOR); var second = row(failed); var third = row(later); var fourth = row(INSPECTOR);
        when(assignments.list(isNull(), eq(1), eq(4), any()))
                .thenReturn(new StaffAssignmentQuery.Page(List.of(first, second, third, fourth), 11));
        when(inspectors.loadInspectorOrganizationName(INSPECTOR)).thenReturn("Known organisation");
        when(inspectors.loadInspectorOrganizationName(failed)).thenThrow(new EligibilityUnavailableException());
        var response = mvc.perform(request("?page=1&size=4", "OPERATOR")).andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(1)).andExpect(jsonPath("$.size").value(4))
                .andExpect(jsonPath("$.totalElements").value(11)).andExpect(jsonPath("$.totalPages").value(3))
                .andExpect(jsonPath("$.content.length()").value(4))
                .andExpect(jsonPath("$.content[0].commissionId").value(first.commissionId()))
                .andExpect(jsonPath("$.content[1].commissionId").value(second.commissionId()))
                .andExpect(jsonPath("$.content[2].commissionId").value(third.commissionId()))
                .andExpect(jsonPath("$.content[3].commissionId").value(fourth.commissionId())).andReturn();
        var content = json.readTree(response.getResponse().getContentAsString()).path("content");
        assertThat(content.get(0).get("inspectorOrgName").asText()).isEqualTo("Known organisation");
        assertThat(content.get(1).get("inspectorOrgName").isNull()).isTrue();
        assertThat(content.get(2).get("inspectorOrgName").isNull()).isTrue();
        assertThat(content.get(3).get("inspectorOrgName").asText()).isEqualTo("Known organisation");
        verify(inspectors).loadInspectorOrganizationName(INSPECTOR);
        verify(inspectors).loadInspectorOrganizationName(failed);
        verifyNoMoreInteractions(inspectors);
    }

    @ParameterizedTest @ValueSource(strings = {"BUYER", "SELLER", "ADMIN", "INSPECTOR", "ARBITRATOR"})
    void onlyOperatorCanReadAssignments(String role) throws Exception {
        mvc.perform(request("", role)).andExpect(status().isForbidden());
        verifyNoInteractions(assignments, inspectors);
    }
    @Test void missingAuthenticationIsRejected() throws Exception {
        mvc.perform(get(PATH)).andExpect(status().isUnauthorized());
        verifyNoInteractions(assignments, inspectors);
    }
    @ParameterizedTest @ValueSource(strings = {"?status=OTHER", "?status=", "?page=-1", "?page=10001", "?size=0", "?size=101", "?page=abc", "?size=1.5"})
    void invalidFiltersNeverReachPersistence(String query) throws Exception {
        mvc.perform(request(query, "OPERATOR")).andExpect(status().isBadRequest());
        verifyNoInteractions(assignments, inspectors);
    }
}
