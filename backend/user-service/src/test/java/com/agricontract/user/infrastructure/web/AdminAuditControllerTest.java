package com.agricontract.user.infrastructure.web;

import com.agricontract.user.application.dto.KycReadRow;
import com.agricontract.user.application.dto.PageResult;
import com.agricontract.user.application.dto.RoleChangeRow;
import com.agricontract.user.application.usecase.ListKycReadsUseCase;
import com.agricontract.user.application.usecase.ListRoleChangesUseCase;
import com.agricontract.user.infrastructure.config.SecurityConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.Instant;
import java.util.List;

import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// listRoleChanges and listKycReads (#911): ADMIN only, filters and page bounds.
@WebMvcTest(AdminAuditController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = {
        "gateway.internal-secret=test-gateway-secret",
        "service.internal-secret=test-internal-secret"
})
class AdminAuditControllerTest {

    private static final String ROLE_CHANGES = "/api/v1/admin/role-changes";
    private static final String KYC_READS = "/api/v1/admin/kyc-reads";
    private static final String USER = "9b0c8f0e-2f43-4a51-9d8c-1d6f3f1e7a10";
    private static final Instant AT = Instant.parse("2026-12-01T02:00:00Z");

    @Autowired private MockMvc mockMvc;
    @MockBean private ListRoleChangesUseCase roleChanges;
    @MockBean private ListKycReadsUseCase kycReads;

    private static MockHttpServletRequestBuilder as(String role, String url) {
        return get(url).header("X-Gateway-Secret", "test-gateway-secret").header("X-User-Id", "caller")
                .header("X-User-Role", role);
    }

    @Test
    void anAdmin_getsBothLists_withTheirFilters() throws Exception {
        when(roleChanges.execute(USER, 1, 5)).thenReturn(new PageResult<>(List.of(new RoleChangeRow(AT, "a", USER,
                null, "BUYER", "OPERATOR", "APPLIED")), 1, 5, 6));
        mockMvc.perform(as("ADMIN", ROLE_CHANGES + "?targetUserId=" + USER + "&page=1&size=5"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content[0].newRole").value("OPERATOR"))
                .andExpect(jsonPath("$.totalPages").value(2)).andExpect(jsonPath("$.first").doesNotExist());

        when(kycReads.execute(USER, AT, AT.plusSeconds(60), 0, 20)).thenReturn(new PageResult<>(List.of(
                new KycReadRow(AT, USER, "OPERATOR", "KYC_PROFILE", "p")), 0, 20, 1));
        mockMvc.perform(as("ADMIN", KYC_READS).param("actorId", USER).param("from", "2026-12-01T09:00:00+07:00")
                        .param("to", "2026-12-01T02:01:00Z"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content[0].resourceType").value("KYC_PROFILE"));
    }

    @Test
    void everyOtherRole_isRefused() throws Exception {
        for (String role : List.of("OPERATOR", "ARBITRATOR", "INSPECTOR", "BUYER", "SELLER")) {
            mockMvc.perform(as(role, ROLE_CHANGES)).andExpect(status().isForbidden());
            mockMvc.perform(as(role, KYC_READS)).andExpect(status().isForbidden());
        }
        verifyNoInteractions(roleChanges, kycReads);
    }

    @Test
    void badParameters_are400() throws Exception {
        for (String bad : List.of(ROLE_CHANGES + "?targetUserId=x", ROLE_CHANGES + "?size=101",
                ROLE_CHANGES + "?page=-1", KYC_READS + "?from=yesterday", KYC_READS + "?page=10001",
                KYC_READS + "?actorId=1")) {
            mockMvc.perform(as("ADMIN", bad)).andExpect(status().isBadRequest());
        }
        verifyNoInteractions(roleChanges, kycReads);
    }
}
