package com.agricontract.user.infrastructure.web;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.agricontract.user.infrastructure.contract.FrozenSchemas;
import com.agricontract.user.domain.exception.OrganizationNotFoundException;
import com.agricontract.user.application.dto.PartyDetailsResponse;
import com.agricontract.user.application.usecase.GetOrganizationPartyDetailsUseCase;
import com.agricontract.user.application.dto.OrganizationMembershipInternalResponse;
import com.agricontract.user.application.usecase.GetOrganizationMembershipInternalUseCase;
import com.agricontract.user.infrastructure.config.SecurityConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// getOrganizationMembershipInternal (#836): service secret only, bare body.
@WebMvcTest(InternalOrganizationController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = {
        "gateway.internal-secret=test-gateway-secret",
        "service.internal-secret=test-internal-secret"
})
class InternalOrganizationControllerTest {

    private static final String USER = "9b0c8f0e-2f43-4a51-9d8c-1d6f3f1e7a10";
    private static final String URL = "/internal/v1/organizations/members/" + USER;

    @Autowired private MockMvc mockMvc;
    @MockBean private GetOrganizationMembershipInternalUseCase useCase;
    @MockBean private com.agricontract.user.application.usecase.CheckOrganizationAuthorityUseCase authority;
    @MockBean private GetOrganizationPartyDetailsUseCase partyDetails;

    @Test
    void withTheServiceSecret_isTheBareMembership() throws Exception {
        when(useCase.execute(USER)).thenReturn(new OrganizationMembershipInternalResponse(USER,
                "6f1c2a5e-0000-4000-8000-000000000001", "HTX Ea Tu", "SELLER", "VERIFIED", null,
                List.of("TRADE"), false));

        mockMvc.perform(get(URL).header("X-Internal-Secret", "test-internal-secret"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.organizationId").value("6f1c2a5e-0000-4000-8000-000000000001"))
                .andExpect(jsonPath("$.permissions[0]").value("TRADE"))
                .andExpect(jsonPath("$.data").doesNotExist());
    }

    @Test
    void authorityCheck_answersTheDecision_toAServiceOnly() throws Exception {
        String body = "{\"userId\":\"" + USER + "\",\"organizationId\":\"" + USER + "\",\"permission\":\"SIGN\"}";
        when(authority.execute(USER, USER, com.agricontract.user.domain.model.vo.OrganizationPermission.SIGN))
                .thenReturn(com.agricontract.user.application.dto.OrganizationAuthorityDecision
                        .refused("AUTHORIZATION_EXPIRED"));
        var check = org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .post("/internal/v1/organizations/authority-checks").contentType("application/json").content(body);

        mockMvc.perform(check.header("X-Internal-Secret", "test-internal-secret")).andExpect(status().isOk())
                .andExpect(jsonPath("$.allowed").value(false))
                .andExpect(jsonPath("$.reason").value("AUTHORIZATION_EXPIRED"));
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                .post("/internal/v1/organizations/authority-checks").contentType("application/json").content(body)
                .header("X-Gateway-Secret", "test-gateway-secret").header("X-User-Id", USER)
                .header("X-User-Role", "SELLER")).andExpect(status().is4xxClientError());
    }

    @Test
    void partyDetails_goToAServiceOnly_andAnUnknownOrganizationIs404() throws Exception {
        String url = "/internal/v1/organizations/" + USER + "/party-details";
        when(partyDetails.execute(USER)).thenReturn(new PartyDetailsResponse(USER, "ENTERPRISE", "Cty Xuat Khau",
                "0312345678", "Quan 7, TP. HCM"));
        String body = mockMvc.perform(get(url).header("X-Internal-Secret", "test-internal-secret"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        FrozenSchemas.assertApi("PartySnapshot", new ObjectMapper().readTree(body));

        mockMvc.perform(get(url).header("X-Gateway-Secret", "test-gateway-secret").header("X-User-Id", USER)
                .header("X-User-Role", "SELLER")).andExpect(status().is4xxClientError());

        when(partyDetails.execute(USER)).thenThrow(OrganizationNotFoundException.organization(USER));
        mockMvc.perform(get(url).header("X-Internal-Secret", "test-internal-secret"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("ORGANIZATION_NOT_FOUND"));
    }

    @Test
    void aGatewayUser_neverReachesIt() throws Exception {
        mockMvc.perform(get(URL).header("X-Gateway-Secret", "test-gateway-secret")
                        .header("X-User-Id", USER).header("X-User-Role", "SELLER"))
                .andExpect(status().is4xxClientError());
        verifyNoInteractions(useCase);
    }
}
