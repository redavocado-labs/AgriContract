package com.agricontract.user.infrastructure.web;

import com.agricontract.user.application.dto.ConsentCheckQuery;
import com.agricontract.user.application.dto.ConsentStateResponse;
import com.agricontract.user.application.dto.ConsentStatementResponse;
import com.agricontract.user.application.dto.PageResult;
import com.agricontract.user.application.dto.SetConsentCommand;
import com.agricontract.user.application.exception.DependencyUnavailableException;
import com.agricontract.user.application.usecase.CheckConsentsUseCase;
import com.agricontract.user.application.usecase.GetConsentStatementUseCase;
import com.agricontract.user.application.usecase.ListMyConsentsUseCase;
import com.agricontract.user.application.usecase.SetConsentUseCase;
import com.agricontract.user.domain.exception.ConsentConflictException;
import com.agricontract.user.domain.exception.ConsentNotFoundException;
import com.agricontract.user.domain.exception.ConsentScopeNotOwnedException;
import com.agricontract.user.domain.model.vo.ConsentCode;
import com.agricontract.user.domain.model.vo.ConsentScopeType;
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

import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Consent endpoints (#851): who may call them, the body rules and each error code.
@WebMvcTest({ConsentController.class, InternalConsentController.class})
@Import(SecurityConfig.class)
@TestPropertySource(properties = {
        "gateway.internal-secret=test-gateway-secret",
        "service.internal-secret=test-internal-secret"
})
class ConsentControllerTest {

    private static final String ROOT = "/api/v1/consents";
    private static final String CHECKS = "/internal/v1/consents/checks";
    private static final String LISTING = "9b0c8f0e-2f43-4a51-9d8c-1d6f3f1e7a10";
    private static final UUID KEY = UUID.fromString("0b5e6c3a-1d2f-4e5a-8b9c-0d1e2f3a4b5c");
    private static final String HASH = "a".repeat(64);
    private static final String BODY = "{\"code\":\"LISTING_AUTO_INTRODUCTION\",\"scopeType\":\"LISTING\","
            + "\"scopeId\":\"" + LISTING + "\",\"granted\":true,\"statementVersion\":\"1.0\","
            + "\"presentedStatementHash\":\"" + HASH + "\"}";

    @Autowired private MockMvc mockMvc;
    @MockBean private GetConsentStatementUseCase statement;
    @MockBean private ListMyConsentsUseCase mine;
    @MockBean private SetConsentUseCase set;
    @MockBean private CheckConsentsUseCase checks;

    private static MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder request, String role) {
        return request.header("X-Gateway-Secret", "test-gateway-secret").header("X-User-Id", "caller")
                .header("X-User-Role", role).contentType(MediaType.APPLICATION_JSON);
    }

    private static MockHttpServletRequestBuilder change(String body) {
        return as(put(ROOT), "SELLER").header("Idempotency-Key", KEY.toString()).content(body);
    }

    @Test
    void theWording_isPublic_andAnUnknownCodeIs404() throws Exception {
        when(statement.execute("TERMS_OF_USE")).thenReturn(new ConsentStatementResponse(ConsentCode.TERMS_OF_USE,
                ConsentScopeType.PLATFORM, "2026.12", HASH, "Toi dong y", "/terms"));
        when(statement.execute("OTHER")).thenThrow(ConsentNotFoundException.statement("OTHER"));

        mockMvc.perform(get(ROOT + "/statements/TERMS_OF_USE").header("X-Gateway-Secret", "test-gateway-secret"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.statementHash").value(HASH));
        mockMvc.perform(get(ROOT + "/statements/OTHER").header("X-Gateway-Secret", "test-gateway-secret"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("CONSENT_STATEMENT_NOT_FOUND"));
    }

    @Test
    void theLedger_isForTradingAccounts() throws Exception {
        when(mine.history("caller", ConsentCode.TERMS_OF_USE, "platform", 1, 5))
                .thenReturn(new PageResult<>(List.of(), 1, 5, 5));
        mockMvc.perform(as(get(ROOT + "?code=TERMS_OF_USE"), "BUYER")).andExpect(status().isOk());
        verify(mine).current("caller", ConsentCode.TERMS_OF_USE, null);
        mockMvc.perform(as(get(ROOT + "/history?code=TERMS_OF_USE&scopeId=platform&page=1&size=5"), "SELLER"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(5));
        mockMvc.perform(change(BODY)).andExpect(status().isOk());
        verify(set).execute(new SetConsentCommand("caller", KEY, ConsentCode.LISTING_AUTO_INTRODUCTION,
                ConsentScopeType.LISTING, LISTING, true, "1.0", HASH));

        reset(mine, set);
        for (String role : List.of("OPERATOR", "ADMIN", "ARBITRATOR", "INSPECTOR")) {
            mockMvc.perform(as(get(ROOT), role)).andExpect(status().isForbidden());
            mockMvc.perform(as(get(ROOT + "/history"), role)).andExpect(status().isForbidden());
            mockMvc.perform(as(put(ROOT), role).header("Idempotency-Key", KEY.toString()).content(BODY))
                    .andExpect(status().isForbidden());
        }
        mockMvc.perform(get(ROOT).header("X-Gateway-Secret", "test-gateway-secret"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(mine, set);
    }

    @Test
    void badRequests_are400() throws Exception {
        for (String body : List.of("{}", BODY.replace("LISTING_AUTO_INTRODUCTION", "OTHER"),
                BODY.replace("true", "null"), BODY.replace(HASH, "abc"), BODY.replace("\"1.0\"", "\"\""),
                BODY.replace("{", "{\"userId\":\"someone\","))) {
            mockMvc.perform(change(body)).andExpect(status().isBadRequest());
        }
        mockMvc.perform(as(put(ROOT), "SELLER").content(BODY)).andExpect(status().isBadRequest());
        for (String query : List.of("?code=OTHER", "/history?page=-1", "/history?size=101")) {
            mockMvc.perform(as(get(ROOT + query), "SELLER")).andExpect(status().isBadRequest());
        }
        verifyNoInteractions(set, mine);
    }

    @Test
    void eachRefusal_hasItsStatusAndCode() throws Exception {
        for (String code : List.of("CONSENT_STATEMENT_OUTDATED", "CONSENT_CONTENT_MISMATCH",
                "CONSENT_NOT_WITHDRAWABLE")) {
            refused(new ConsentConflictException(code, "no"), 409, code);
        }
        refused(new ConsentScopeNotOwnedException(), 403, "CONSENT_SCOPE_NOT_OWNED");
        refused(ConsentNotFoundException.scope(LISTING), 404, "CONSENT_SCOPE_NOT_FOUND");
        refused(new DependencyUnavailableException("down"), 503, "DEPENDENCY_UNAVAILABLE");
    }

    private void refused(RuntimeException failure, int expected, String code) throws Exception {
        reset(set);
        when(set.execute(any())).thenThrow(failure);
        mockMvc.perform(change(BODY)).andExpect(status().is(expected)).andExpect(jsonPath("$.code").value(code));
    }

    @Test
    void theInternalCheck_isForServices_andTakesOneToFiftyChecks() throws Exception {
        String check = "{\"code\":\"LISTING_AUTO_INTRODUCTION\",\"scopeType\":\"LISTING\",\"scopeId\":\""
                + LISTING + "\"}";
        when(checks.execute(List.of(new ConsentCheckQuery(ConsentCode.LISTING_AUTO_INTRODUCTION,
                ConsentScopeType.LISTING, LISTING)))).thenReturn(List.of(ConsentStateResponse.neverGiven(
                        ConsentCode.LISTING_AUTO_INTRODUCTION, LISTING)));

        mockMvc.perform(internal("{\"checks\":[" + check + "]}")).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].granted").value(false)).andExpect(jsonPath("$[0].scopeId").value(LISTING));
        reset(checks);
        for (String body : List.of("{}", "{\"checks\":[]}", "{\"checks\":[null]}",
                "{\"checks\":[" + (check + ",").repeat(50) + check + "]}")) {
            mockMvc.perform(internal(body)).andExpect(status().isBadRequest());
        }
        mockMvc.perform(as(post(CHECKS), "SELLER").content("{\"checks\":[" + check + "]}"))
                .andExpect(status().is4xxClientError());
        verifyNoInteractions(checks);
    }

    private static MockHttpServletRequestBuilder internal(String body) {
        return post(CHECKS).header("X-Internal-Secret", "test-internal-secret")
                .contentType(MediaType.APPLICATION_JSON).content(body);
    }
}
