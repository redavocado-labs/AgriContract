package com.agricontract.user.infrastructure.web;

import com.agricontract.user.application.usecase.LeaveMyOrganizationUseCase;
import com.agricontract.user.application.dto.OrganizationInvitationResponse;
import com.agricontract.user.application.usecase.AnswerOrganizationInvitationUseCase;
import com.agricontract.user.application.usecase.CancelOrganizationInvitationUseCase;
import com.agricontract.user.application.usecase.InviteOrganizationMemberUseCase;
import com.agricontract.user.application.usecase.ListMyOrganizationAuthorizationsUseCase;
import com.agricontract.user.application.usecase.ListMyOrganizationMembersUseCase;
import com.agricontract.user.application.usecase.ListOrganizationInvitationsUseCase;
import com.agricontract.user.application.usecase.RemoveOrganizationMemberUseCase;
import com.agricontract.user.application.usecase.RevokeMemberAuthorizationUseCase;
import com.agricontract.user.application.usecase.SetMemberTradePermissionUseCase;
import com.agricontract.user.application.usecase.SubmitOrganizationAuthorizationUseCase;
import com.agricontract.user.domain.exception.OrganizationMembershipConflictException;
import com.agricontract.user.domain.model.vo.OrganizationPermission;
import com.agricontract.user.infrastructure.config.SecurityConfig;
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
import java.util.Set;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Member endpoints (#837): BUYER/SELLER only, the actor from the principal, statuses and error codes.
@WebMvcTest(OrganizationMemberController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = {
        "gateway.internal-secret=test-gateway-secret",
        "service.internal-secret=test-internal-secret"
})
class OrganizationMemberControllerTest {

    private static final String ROOT = "/api/v1/organizations";
    private static final String MEMBER = "9b0c8f0e-2f43-4a51-9d8c-1d6f3f1e7a10";
    private static final UUID KEY = UUID.fromString("0b5e6c3a-1d2f-4e5a-8b9c-0d1e2f3a4b5c");

    @Autowired private MockMvc mockMvc;
    @MockBean private ListMyOrganizationMembersUseCase listMembers;
    @MockBean private RemoveOrganizationMemberUseCase remove;
    @MockBean private SetMemberTradePermissionUseCase trade;
    @MockBean private RevokeMemberAuthorizationUseCase revoke;
    @MockBean private ListMyOrganizationAuthorizationsUseCase listAuthorizations;
    @MockBean private SubmitOrganizationAuthorizationUseCase submit;
    @MockBean private InviteOrganizationMemberUseCase invite;
    @MockBean private ListOrganizationInvitationsUseCase invitations;
    @MockBean private CancelOrganizationInvitationUseCase cancel;
    @MockBean private AnswerOrganizationInvitationUseCase answer;
    @MockBean private LeaveMyOrganizationUseCase leave;

    private static MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder request, String role) {
        return request.header("X-Gateway-Secret", "test-gateway-secret").header("X-User-Id", "caller")
                .header("X-User-Role", role).header("Idempotency-Key", KEY.toString())
                .contentType(MediaType.APPLICATION_JSON);
    }

    @Test
    void theActorIsThePrincipal_andStatusesFollowTheContract() throws Exception {
        when(invite.execute("caller", KEY, "lan@example.com", Set.of(OrganizationPermission.TRADE))).thenReturn(
                new OrganizationInvitationResponse("i", "o", "Cty", "lan@example.com", List.of("TRADE"), "PENDING",
                        Instant.parse("2027-01-06T00:00:00Z")));
        mockMvc.perform(as(post(ROOT + "/me/invitations"), "BUYER")
                        .content("{\"email\":\"lan@example.com\",\"permissions\":[\"TRADE\"]}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.status").value("PENDING"));
        mockMvc.perform(as(put(ROOT + "/me/members/" + MEMBER + "/trade-permission"), "SELLER")
                .content("{\"granted\":false}")).andExpect(status().isNoContent());
        verify(trade).execute("caller", KEY, MEMBER, false);
        mockMvc.perform(as(post(ROOT + "/me/members/" + MEMBER + "/authorization/revoke"), "SELLER")
                .content("{\"permissions\":[\"SIGN\"]}")).andExpect(status().isNoContent());
        verify(revoke).execute("caller", KEY, MEMBER, Set.of(OrganizationPermission.SIGN), null);
        mockMvc.perform(as(post(ROOT + "/invitations/" + MEMBER + "/accept"), "BUYER"))
                .andExpect(status().isNoContent());
        verify(answer).accept("caller", KEY, MEMBER);
        mockMvc.perform(as(post(ROOT + "/me/authorizations"), "BUYER").content("{\"memberUserId\":\"" + MEMBER
                        + "\",\"permissions\":[\"SIGN\"],\"documentId\":\"" + MEMBER + "\",\"expiresOn\":\"2027-06-30\"}"))
                .andExpect(status().isAccepted());
        mockMvc.perform(as(post(ROOT + "/me/leave"), "SELLER")).andExpect(status().isNoContent());
        verify(leave).execute("caller", KEY);
        // not swallowed by GET /organizations/{organizationId}
        mockMvc.perform(as(get(ROOT + "/invitations/received"), "BUYER")).andExpect(status().isOk());
    }

    @Test
    void aConflictCarriesItsCode() throws Exception {
        doThrow(new OrganizationMembershipConflictException(OrganizationMembershipConflictException.MEMBER, "no"))
                .when(remove).execute(eq("caller"), any(), eq(MEMBER));
        mockMvc.perform(as(delete(ROOT + "/me/members/" + MEMBER), "BUYER")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ORGANIZATION_MEMBER_STATE_CONFLICT"));
    }

    @Test
    void badBodies_are400() throws Exception {
        mockMvc.perform(as(put(ROOT + "/me/members/" + MEMBER + "/trade-permission"), "BUYER").content("{}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(as(post(ROOT + "/me/invitations"), "BUYER")
                        .content("{\"email\":\"0901234567\",\"permissions\":[\"TRADE\"]}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(as(post(ROOT + "/me/members/" + MEMBER + "/authorization/revoke"), "BUYER")
                .content("{\"permissions\":[]}")).andExpect(status().isBadRequest());
        mockMvc.perform(as(post(ROOT + "/me/authorizations"), "BUYER").content("{\"memberUserId\":\"" + MEMBER
                        + "\",\"permissions\":[\"SIGN\"],\"documentId\":\"" + MEMBER + "\"}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(trade, invite, revoke, submit);
    }

    @Test
    void staff_areRefused() throws Exception {
        for (String role : List.of("OPERATOR", "ADMIN")) {
            mockMvc.perform(as(get(ROOT + "/me/members"), role)).andExpect(status().isForbidden());
            mockMvc.perform(as(post(ROOT + "/me/leave"), role)).andExpect(status().isForbidden());
            mockMvc.perform(as(delete(ROOT + "/me/members/" + MEMBER), role)).andExpect(status().isForbidden());
        }
        verifyNoInteractions(listMembers, remove);
    }
}
