package com.agricontract.user.infrastructure.web;

import com.agricontract.user.application.dto.AccountRowResponse;
import com.agricontract.user.application.dto.CreateStaffAccountCommand;
import com.agricontract.user.application.dto.PageResult;
import com.agricontract.user.application.dto.SearchAccountsQuery;
import com.agricontract.user.application.dto.StaffAccountResponse;
import com.agricontract.user.application.dto.StaffLockCommand;
import com.agricontract.user.application.exception.IdempotencyKeyReusedException;
import com.agricontract.user.application.exception.IdentityAccountExistsException;
import com.agricontract.user.application.exception.IdentityProviderUnavailableException;
import com.agricontract.user.application.usecase.CreateStaffAccountUseCase;
import com.agricontract.user.application.usecase.LockStaffAccountUseCase;
import com.agricontract.user.application.usecase.SearchAccountsUseCase;
import com.agricontract.user.domain.exception.LastAdminProtectedException;
import com.agricontract.user.domain.exception.SelfStaffLockException;
import com.agricontract.user.domain.model.vo.Role;
import com.agricontract.user.domain.model.vo.VerificationStatus;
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
import java.util.NoSuchElementException;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest({AdminStaffController.class, AdminAccountController.class})
@Import(SecurityConfig.class)
@TestPropertySource(properties = {
        "gateway.internal-secret=test-gateway-secret",
        "service.internal-secret=test-internal-secret"
})
class AdminStaffControllerTest {

    private static final String ACTOR = "0e66c774-e2dd-42fb-9d4c-d8e4a2d20250";
    private static final String TARGET = "33eeb16a-f9e0-43ad-97fb-b350b1dfa942";
    private static final UUID KEY = UUID.fromString("9b1e6a52-3f4c-4d8e-a1b2-c3d4e5f60718");
    private static final String CREATE_BODY =
            "{\"email\":\"op@example.test\",\"displayName\":\"Ban Van hanh\",\"role\":\"OPERATOR\"}";
    private static final String LOCK_BODY = "{\"reason\":\"Left the company on 19/12\"}";
    private static final StaffAccountResponse ACCOUNT = new StaffAccountResponse(TARGET, "op@example.test",
            "Ban Van hanh", Role.OPERATOR, true, null, Instant.parse("2026-12-20T03:00:00Z"), null);

    @Autowired private MockMvc mockMvc;

    @MockBean private CreateStaffAccountUseCase createUseCase;
    @MockBean private LockStaffAccountUseCase lockUseCase;
    @MockBean private SearchAccountsUseCase searchUseCase;

    private MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder request, String roles) {
        return request.header("X-Gateway-Secret", "test-gateway-secret")
                .header("X-User-Id", ACTOR)
                .header("X-User-Role", roles);
    }

    private MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, String body) {
        return request.header("Idempotency-Key", KEY.toString()).contentType(MediaType.APPLICATION_JSON).content(body);
    }

    // --- createStaffAccount ---

    @Test
    void create_asAdmin_is201WithTheAccount_andTheActorFromThePrincipal() throws Exception {
        when(createUseCase.execute(any())).thenReturn(ACCOUNT);

        mockMvc.perform(json(as(post("/api/v1/admin/staff"), "default-roles-agricontract,ADMIN"), CREATE_BODY))
                .andExpect(status().isCreated())
                .andExpect(content().json("""
                        {"userId":"%s","email":"op@example.test","displayName":"Ban Van hanh","role":"OPERATOR",
                         "enabled":true,"authorizationExpiresAt":null,"createdAt":"2026-12-20T03:00:00Z",
                         "lockedAt":null}""".formatted(TARGET), true));

        verify(createUseCase).execute(new CreateStaffAccountCommand(ACTOR, KEY, "op@example.test", "Ban Van hanh",
                Role.OPERATOR));
    }

    @Test
    void create_otherStaffRoles_areForbidden() throws Exception {
        for (String role : List.of("OPERATOR", "ARBITRATOR", "INSPECTOR", "BUYER", "SELLER")) {
            mockMvc.perform(json(as(post("/api/v1/admin/staff"), role), CREATE_BODY))
                    .andExpect(status().isForbidden());
        }
        verifyNoInteractions(createUseCase);
    }

    @Test
    void create_withoutGatewaySecret_isForbidden() throws Exception {
        mockMvc.perform(json(post("/api/v1/admin/staff"), CREATE_BODY)).andExpect(status().isForbidden());
        verifyNoInteractions(createUseCase);
    }

    @Test
    void create_withoutIdempotencyKey_isABadRequest() throws Exception {
        mockMvc.perform(as(post("/api/v1/admin/staff"), "ADMIN").contentType(MediaType.APPLICATION_JSON)
                        .content(CREATE_BODY))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(createUseCase);
    }

    @Test
    void create_invalidBodies_areBadRequests() throws Exception {
        for (String body : List.of(
                "{\"email\":\"not-an-email\",\"displayName\":\"Ban Van hanh\",\"role\":\"OPERATOR\"}",
                "{\"email\":\"op@example.test\",\"displayName\":\"B\",\"role\":\"OPERATOR\"}",
                "{\"email\":\"op@example.test\",\"displayName\":\"Ban Van hanh\"}",
                "{\"email\":\"op@example.test\",\"displayName\":\"Ban Van hanh\",\"role\":4}",
                "{\"email\":\"op@example.test\",\"displayName\":\"Ban Van hanh\",\"role\":\"OPERATOR\",\"x\":1}")) {
            mockMvc.perform(json(as(post("/api/v1/admin/staff"), "ADMIN"), body))
                    .andExpect(status().isBadRequest());
        }
        verifyNoInteractions(createUseCase);
    }

    @Test
    void create_tradingRole_isABadRequestFromTheUseCase() throws Exception {
        when(createUseCase.execute(any())).thenThrow(new IllegalArgumentException("role must be a staff role"));

        mockMvc.perform(json(as(post("/api/v1/admin/staff"), "ADMIN"),
                        "{\"email\":\"b@example.test\",\"displayName\":\"Cong ty\",\"role\":\"BUYER\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    @Test
    void create_emailInUse_isAConflict() throws Exception {
        when(createUseCase.execute(any())).thenThrow(new IdentityAccountExistsException());

        mockMvc.perform(json(as(post("/api/v1/admin/staff"), "ADMIN"), CREATE_BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("EMAIL_ALREADY_CLAIMED"));
    }

    @Test
    void create_keyReused_isAConflict() throws Exception {
        when(createUseCase.execute(any())).thenThrow(new IdempotencyKeyReusedException());

        mockMvc.perform(json(as(post("/api/v1/admin/staff"), "ADMIN"), CREATE_BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("IDEMPOTENCY_KEY_REUSED"));
    }

    @Test
    void create_keycloakDown_isUnavailable() throws Exception {
        when(createUseCase.execute(any())).thenThrow(new IdentityProviderUnavailableException("down", null));

        mockMvc.perform(json(as(post("/api/v1/admin/staff"), "ADMIN"), CREATE_BODY))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("IDENTITY_PROVIDER_UNAVAILABLE"));
    }

    // --- lock / unlock ---

    @Test
    void lock_asAdmin_passesTargetActorKeyAndReason() throws Exception {
        when(lockUseCase.lock(any())).thenReturn(ACCOUNT);

        mockMvc.perform(json(as(post("/api/v1/admin/staff/" + TARGET + "/lock"), "ADMIN"), LOCK_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(TARGET));

        verify(lockUseCase).lock(new StaffLockCommand(ACTOR, KEY, TARGET, "Left the company on 19/12"));
    }

    @Test
    void unlock_asAdmin_passesTargetActorKeyAndReason() throws Exception {
        when(lockUseCase.unlock(any())).thenReturn(ACCOUNT);

        mockMvc.perform(json(as(post("/api/v1/admin/staff/" + TARGET + "/unlock"), "ADMIN"), LOCK_BODY))
                .andExpect(status().isOk());

        verify(lockUseCase).unlock(new StaffLockCommand(ACTOR, KEY, TARGET, "Left the company on 19/12"));
    }

    @Test
    void lock_asOperator_isForbidden() throws Exception {
        mockMvc.perform(json(as(post("/api/v1/admin/staff/" + TARGET + "/lock"), "OPERATOR"), LOCK_BODY))
                .andExpect(status().isForbidden());
        mockMvc.perform(json(as(post("/api/v1/admin/staff/" + TARGET + "/unlock"), "ARBITRATOR"), LOCK_BODY))
                .andExpect(status().isForbidden());
        verifyNoInteractions(lockUseCase);
    }

    @Test
    void lock_reasonMissingOrShorterThanTen_isABadRequest() throws Exception {
        for (String body : List.of("{}", "{\"reason\":\"too short\"}", "{\"reason\":\"          \"}")) {
            mockMvc.perform(json(as(post("/api/v1/admin/staff/" + TARGET + "/lock"), "ADMIN"), body))
                    .andExpect(status().isBadRequest());
        }
        verifyNoInteractions(lockUseCase);
    }

    @Test
    void lock_self_isForbidden() throws Exception {
        when(lockUseCase.lock(any())).thenThrow(new SelfStaffLockException(ACTOR));

        mockMvc.perform(json(as(post("/api/v1/admin/staff/" + ACTOR + "/lock"), "ADMIN"), LOCK_BODY))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("SELF_STAFF_LOCK"));
    }

    @Test
    void lock_lastAdmin_isAConflict() throws Exception {
        when(lockUseCase.lock(any())).thenThrow(new LastAdminProtectedException());

        mockMvc.perform(json(as(post("/api/v1/admin/staff/" + TARGET + "/lock"), "ADMIN"), LOCK_BODY))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LAST_ADMIN_PROTECTED"));
    }

    @Test
    void lock_unknownOrTradingAccount_isNotFound() throws Exception {
        when(lockUseCase.lock(any())).thenThrow(new NoSuchElementException("Staff account not found"));

        mockMvc.perform(json(as(post("/api/v1/admin/staff/" + TARGET + "/lock"), "ADMIN"), LOCK_BODY))
                .andExpect(status().isNotFound());
    }

    @Test
    void inspectorLicence_isNotOpenYet() throws Exception {
        mockMvc.perform(json(as(put("/api/v1/admin/staff/" + TARGET + "/inspector-licence"), "OPERATOR"),
                        "{\"authorizationExpiresAt\":null}"))
                .andExpect(status().isForbidden());
    }

    // --- searchAccounts ---

    @Test
    void search_staffRoles_getAPageWithExactlyTheContractFields() throws Exception {
        when(searchUseCase.execute(any())).thenReturn(new PageResult<>(List.of(new AccountRowResponse(TARGET,
                "Giam dinh", Role.INSPECTOR, VerificationStatus.VERIFIED)), 0, 20, 21));

        for (String role : List.of("ADMIN", "OPERATOR", "ARBITRATOR")) {
            mockMvc.perform(as(get("/api/v1/admin/accounts").param("role", "INSPECTOR"), role))
                    .andExpect(status().isOk())
                    .andExpect(content().json("""
                            {"content":[{"userId":"%s","organizationName":"Giam dinh","role":"INSPECTOR",
                             "verificationStatus":"VERIFIED"}],"page":0,"size":20,"totalElements":21,
                             "totalPages":2}""".formatted(TARGET), true));
        }
        verify(searchUseCase, org.mockito.Mockito.times(3))
                .execute(new SearchAccountsQuery(null, Role.INSPECTOR, 0, 20));
    }

    @Test
    void search_tradingAndInspectorRoles_areForbidden() throws Exception {
        for (String role : List.of("BUYER", "SELLER", "INSPECTOR")) {
            mockMvc.perform(as(get("/api/v1/admin/accounts").param("q", "Ca phe"), role))
                    .andExpect(status().isForbidden());
        }
        verifyNoInteractions(searchUseCase);
    }

    @Test
    void search_badPaging_isABadRequest() throws Exception {
        mockMvc.perform(as(get("/api/v1/admin/accounts").param("q", "Ca phe").param("size", "101"), "ADMIN"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(as(get("/api/v1/admin/accounts").param("role", "SUPERADMIN"), "ADMIN"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(searchUseCase);
    }
}
