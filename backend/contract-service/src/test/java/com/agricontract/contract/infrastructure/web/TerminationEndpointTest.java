package com.agricontract.contract.infrastructure.web;

import com.agricontract.contract.application.dto.SignChallengeView;
import com.agricontract.contract.application.dto.TerminationCommands;
import com.agricontract.contract.application.usecase.ExecuteTerminationUseCase;
import com.agricontract.contract.application.usecase.MutualTerminationUseCases;
import com.agricontract.contract.infrastructure.config.GatewayAuthDetails;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** golden-flow-api termination/* (D105, D137): bodies, roles, and what reaches the use cases. */
class TerminationEndpointTest {
    private static final UUID CONTRACT = UUID.randomUUID();
    private static final UUID KEY = UUID.randomUUID();
    private static final UUID DECISION = UUID.randomUUID();
    private static final UUID OTP = UUID.randomUUID();
    private static final Instant AUTH_TIME = Instant.parse("2026-12-23T03:00:00Z");
    private static final String HASH = "a".repeat(64);
    private static final String CONSENT = "\"consentStatementVersion\":\"1.0\",\"presentedContentHash\":\"" + HASH + "\"";
    private static final String CODE = "\"otpId\":\"" + OTP + "\",\"otpCode\":\"123456\"";
    private static final String BASIS = "\"attributionDecisionId\":\"" + DECISION + "\"";
    private static final SignChallengeView VIEW = new SignChallengeView(OTP, Instant.parse("2026-12-23T03:05:00Z"));

    private final MutualTerminationUseCases mutual = mock(MutualTerminationUseCases.class);
    private final ExecuteTerminationUseCase breach = mock(ExecuteTerminationUseCase.class);
    private final MockMvc mvc = MockMvcBuilders
            .standaloneSetup(new TerminationController(mutual, breach, new ObjectMapper()))
            .setControllerAdvice(new GlobalExceptionHandler()).build();

    @Test
    void proposeAndConfirm_carryTheConsentThenTheCode() throws Exception {
        when(mutual.initiateConfirm(any())).thenReturn(VIEW);
        var consent = new TerminationCommands.Consent("1.0", HASH);

        call("mutual/propose", "{" + CONSENT + "}", "BUYER").andExpect(status().isNoContent());
        call("mutual/confirm/initiate", "{" + CONSENT + "}", "SELLER").andExpect(status().isOk())
                .andExpect(jsonPath("$.otpId").value(OTP.toString()))
                .andExpect(jsonPath("$.expiresAt").exists());
        call("mutual/confirm", "{" + CODE + "}", "SELLER").andExpect(status().isNoContent());

        verify(mutual).propose(new TerminationCommands.ProposeMutual(CONTRACT.toString(), "user", KEY, consent));
        verify(mutual).initiateConfirm(new TerminationCommands.InitiateConfirmMutual(CONTRACT.toString(), "user", KEY,
                consent, AUTH_TIME));
        verify(mutual).confirm(new TerminationCommands.ConfirmMutual(CONTRACT.toString(), "user", KEY,
                new TerminationCommands.Code(OTP, "123456", AUTH_TIME)));
    }

    @Test
    void terminationForBreach_carriesTheDecisionAtBothSteps() throws Exception {
        when(breach.initiate(any())).thenReturn(VIEW);

        call("execute/initiate", "{" + CONSENT + "," + BASIS + ",\"breachCaseId\":null}", "BUYER")
                .andExpect(status().isOk()).andExpect(jsonPath("$.otpId").value(OTP.toString()));
        call("execute", "{\"terminationType\":\"TERMINATION_FOR_BREACH\"," + BASIS + "," + CODE + "}", "BUYER")
                .andExpect(status().isNoContent());

        verify(breach).initiate(new TerminationCommands.InitiateExecute(CONTRACT.toString(), "user", KEY,
                DECISION.toString(), null, new TerminationCommands.Consent("1.0", HASH), AUTH_TIME));
        verify(breach).execute(new TerminationCommands.Execute(CONTRACT.toString(), "user", KEY, DECISION.toString(),
                null, new TerminationCommands.Code(OTP, "123456", AUTH_TIME)));
    }

    /** An old client that still sends the body of before D137 ends nothing. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', value = {
            "mutual/propose|{}", "mutual/confirm/initiate|{}", "mutual/confirm|{}",
            "mutual/propose|{\"consentStatementVersion\":\"1.0\",\"presentedContentHash\":\"short\"}",
            "mutual/confirm|{\"otpId\":\"6a1b2c3d-4e5f-4a6b-8c7d-9e0f1a2b3c4d\",\"otpCode\":\"12\"}",
            "mutual/confirm|{\"otpId\":\"6a1b2c3d-4e5f-4a6b-8c7d-9e0f1a2b3c4d\",\"otpCode\":\"123456\",\"x\":1}",
            "execute|{\"terminationType\":\"TERMINATION_FOR_BREACH\",\"attributionDecisionId\":\"6a1b2c3d-4e5f-4a6b-8c7d-9e0f1a2b3c4d\"}",
            "execute/initiate|{\"attributionDecisionId\":\"6a1b2c3d-4e5f-4a6b-8c7d-9e0f1a2b3c4d\"}"})
    void aBodyWithoutConsentOrCodeIs400(String path, String body) throws Exception {
        call(path, body, "BUYER").andExpect(status().isBadRequest());
        verifyNoInteractions(mutual, breach);
    }

    @ParameterizedTest
    @CsvSource({"mutual/propose", "mutual/confirm/initiate", "mutual/confirm", "execute/initiate", "execute"})
    void onlyAPartyRoleMayCall(String path) throws Exception {
        for (String role : List.of("ARBITRATOR", "OPERATOR", "ADMIN", "INSPECTOR")) {
            call(path, "{}", role).andExpect(status().isForbidden());
        }
        verifyNoInteractions(mutual, breach);
    }

    private ResultActions call(String path, String body, String role) throws Exception {
        var user = new UsernamePasswordAuthenticationToken("user", null,
                List.of(new SimpleGrantedAuthority("ROLE_" + role)));
        user.setDetails(details());
        return mvc.perform(post("/api/v1/contracts/{id}/termination/" + path, CONTRACT)
                .header("Idempotency-Key", KEY.toString()).contentType(MediaType.APPLICATION_JSON).content(body)
                .principal(user));
    }

    private static GatewayAuthDetails details() {
        return new GatewayAuthDetails(AUTH_TIME);
    }
}
