package com.agricontract.product.infrastructure.web;

import com.agricontract.product.application.dto.PagedResult;
import com.agricontract.product.application.dto.StaffListingRow;
import com.agricontract.product.application.usecase.ModerateListingUseCase;
import com.agricontract.product.application.usecase.SearchListingsForStaffUseCase;
import com.agricontract.product.common.exception.ListingNotFoundException;
import com.agricontract.product.common.exception.UserServiceUnavailableException;
import com.agricontract.product.domain.model.vo.ListingModerationAction;
import com.agricontract.product.domain.model.vo.ListingStatus;
import com.agricontract.product.domain.repository.PageQuery;
import com.agricontract.product.domain.repository.StaffListingFilter;
import com.agricontract.product.infrastructure.config.SecurityConfig;
import com.agricontract.product.infrastructure.contract.FrozenSchemas;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Boundary of the D158 listing moderation API (#901): OPERATOR only, no ADMIN fallback, Idempotency-Key and reason. */
@WebMvcTest(AdminListingController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = {"gateway.internal-secret=gw-secret", "service.internal-secret=svc-secret"})
class AdminListingControllerTest {

    private static final String LISTING = "5c1d7a52-2f34-4b0e-9d0a-0d6f4c3f3a11";
    private static final String SELLER = "8a4e2c11-7d2b-4c3a-9e1f-2b3c4d5e6f70";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @MockBean private SearchListingsForStaffUseCase searchListingsForStaffUseCase;
    @MockBean private ModerateListingUseCase moderateListingUseCase;

    private static MockHttpServletRequestBuilder as(String role, MockHttpServletRequestBuilder request) {
        return request.header("X-Gateway-Secret", "gw-secret")
                .header("X-User-Id", "operator-1").header("X-User-Role", "default-roles-agricontract," + role);
    }

    private static MockHttpServletRequestBuilder moderation(String role, String action, String body) {
        return as(role, post("/api/v1/admin/listings/{id}/" + action, LISTING))
                .header("Idempotency-Key", "k-1").contentType(MediaType.APPLICATION_JSON).content(body);
    }

    @Test
    void search_rowsMatchTheFrozenSchema_andPassTheFilters() throws Exception {
        when(searchListingsForStaffUseCase.execute(any(), any())).thenReturn(new PagedResult<>(List.of(
                new StaffListingRow(LISTING, "Ca phe Robusta", SELLER, null, ListingStatus.AVAILABLE, true,
                        Instant.parse("2026-12-01T03:00:00Z"))), 21, 2));

        String body = mockMvc.perform(as("OPERATOR", get("/api/v1/admin/listings")
                        .param("q", "robusta").param("status", "AVAILABLE").param("suspended", "true")
                        .param("page", "1").param("size", "20")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(21))
                .andExpect(jsonPath("$.content[0].sellerOrgName").isEmpty())
                .andExpect(jsonPath("$.content[0].suspended").value(true))
                .andReturn().getResponse().getContentAsString();
        JsonNode page = objectMapper.readTree(body);
        assertThat(page.fieldNames()).toIterable()
                .containsExactlyInAnyOrder("content", "page", "size", "totalElements", "totalPages");
        FrozenSchemas.assertApiSchema(FrozenSchemas.SUPPLEMENTARY_API, "StaffListingRow", page.get("content").get(0));
        verify(searchListingsForStaffUseCase).execute(
                new StaffListingFilter("robusta", ListingStatus.AVAILABLE, true), PageQuery.of(1, 20));
    }

    @Test
    void search_badQuery_is400() throws Exception {
        mockMvc.perform(as("OPERATOR", get("/api/v1/admin/listings").param("q", "")))
                .andExpect(status().isBadRequest());
        mockMvc.perform(as("OPERATOR", get("/api/v1/admin/listings").param("size", "101")))
                .andExpect(status().isBadRequest());
        mockMvc.perform(as("OPERATOR", get("/api/v1/admin/listings").param("status", "GONE")))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(searchListingsForStaffUseCase);
    }

    @Test
    void suspendAndUnsuspend_204_withTheOperatorFromThePrincipal() throws Exception {
        mockMvc.perform(moderation("OPERATOR", "suspend", "{\"reason\":\"Anh sai san pham\"}"))
                .andExpect(status().isNoContent());
        verify(moderateListingUseCase).execute("operator-1", LISTING, "k-1", ListingModerationAction.SUSPEND,
                "Anh sai san pham");

        mockMvc.perform(moderation("OPERATOR", "unsuspend", "{\"reason\":\"Da sua\"}"))
                .andExpect(status().isNoContent());
        verify(moderateListingUseCase).execute("operator-1", LISTING, "k-1", ListingModerationAction.UNSUSPEND,
                "Da sua");
    }

    @Test
    void reasonAndKeyRequired_is400() throws Exception {
        for (String action : List.of("suspend", "unsuspend")) {
            mockMvc.perform(moderation("OPERATOR", action, "{}")).andExpect(status().isBadRequest());
            mockMvc.perform(moderation("OPERATOR", action, "{\"reason\":\" \"}")).andExpect(status().isBadRequest());
            mockMvc.perform(moderation("OPERATOR", action, "{\"reason\":\"" + "x".repeat(501) + "\"}"))
                    .andExpect(status().isBadRequest());
            mockMvc.perform(as("OPERATOR", post("/api/v1/admin/listings/{id}/" + action, LISTING))
                            .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"x\"}"))
                    .andExpect(status().isBadRequest());
        }
        verifyNoInteractions(moderateListingUseCase);
    }

    @Test
    void stateConflict_409_unknown_404_userServiceDown_503() throws Exception {
        doThrow(new IllegalStateException("already suspended")).when(moderateListingUseCase)
                .execute("operator-1", LISTING, "k-1", ListingModerationAction.SUSPEND, "again");
        mockMvc.perform(moderation("OPERATOR", "suspend", "{\"reason\":\"again\"}"))
                .andExpect(status().isConflict());

        doThrow(new ListingNotFoundException(LISTING)).when(moderateListingUseCase)
                .execute("operator-1", LISTING, "k-1", ListingModerationAction.SUSPEND, "gone");
        mockMvc.perform(moderation("OPERATOR", "suspend", "{\"reason\":\"gone\"}"))
                .andExpect(status().isNotFound());

        doThrow(new UserServiceUnavailableException("down", null)).when(moderateListingUseCase)
                .execute("operator-1", LISTING, "k-1", ListingModerationAction.SUSPEND, "down");
        mockMvc.perform(moderation("OPERATOR", "suspend", "{\"reason\":\"down\"}"))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void otherRoles_are403_withNoAdminFallback() throws Exception {
        for (String role : List.of("ADMIN", "SELLER", "BUYER", "ARBITRATOR")) {
            mockMvc.perform(as(role, get("/api/v1/admin/listings"))).andExpect(status().isForbidden());
            mockMvc.perform(moderation(role, "suspend", "{\"reason\":\"x\"}")).andExpect(status().isForbidden());
            mockMvc.perform(moderation(role, "unsuspend", "{\"reason\":\"x\"}")).andExpect(status().isForbidden());
        }
        verifyNoInteractions(searchListingsForStaffUseCase, moderateListingUseCase);
    }
}
