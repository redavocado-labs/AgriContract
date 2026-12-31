package com.agricontract.user.infrastructure.web;

import com.agricontract.user.application.dto.AccountRecoveryRequestResponse;
import com.agricontract.user.application.dto.AccountRecoverySubmission;
import com.agricontract.user.application.dto.DecideAccountRecoveryCommand;
import com.agricontract.user.application.dto.PageResult;
import com.agricontract.user.application.dto.RecoveryTicketResponse;
import com.agricontract.user.application.usecase.ConfirmPhoneRecoveryUseCase;
import com.agricontract.user.application.usecase.ConfirmRecoveryEmailUseCase;
import com.agricontract.user.application.usecase.DecideAccountRecoveryRequestUseCase;
import com.agricontract.user.application.usecase.ListAccountRecoveryRequestsUseCase;
import com.agricontract.user.application.usecase.ObjectAccountRecoveryUseCase;
import com.agricontract.user.application.usecase.StartPhoneRecoveryUseCase;
import com.agricontract.user.application.usecase.SubmitAccountRecoveryRequestUseCase;
import com.agricontract.user.domain.exception.AccountRecoveryConflictException;
import com.agricontract.user.domain.exception.AccountRecoveryNotFoundException;
import com.agricontract.user.domain.exception.RecoveryCodeRejectedException;
import com.agricontract.user.domain.model.vo.AccountRecoveryStatus;
import com.agricontract.user.infrastructure.config.SecurityConfig;
import com.agricontract.user.infrastructure.contract.FrozenSchemas;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Account recovery endpoints (#876): public steps without a login, the OPERATOR queue, status and error codes.
@WebMvcTest({PublicAccountRecoveryController.class, AdminAccountRecoveryController.class})
@Import(SecurityConfig.class)
@TestPropertySource(properties = {
        "gateway.internal-secret=test-gateway-secret",
        "service.internal-secret=test-internal-secret"
})
class AccountRecoveryControllerTest {

    private static final String PUBLIC = "/api/v1/public/account-recovery";
    private static final String ADMIN = "/api/v1/admin/account-recovery/requests";
    private static final String ID = "6f1c1d52-0e1b-4d7a-9c1e-1b2c3d4e5f60";
    private static final String TOKEN = "t".repeat(43);

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper json;

    @MockBean private StartPhoneRecoveryUseCase start;
    @MockBean private ConfirmPhoneRecoveryUseCase confirmPhone;
    @MockBean private ConfirmRecoveryEmailUseCase confirmEmail;
    @MockBean private SubmitAccountRecoveryRequestUseCase submit;
    @MockBean private ObjectAccountRecoveryUseCase object;
    @MockBean private ListAccountRecoveryRequestsUseCase list;
    @MockBean private DecideAccountRecoveryRequestUseCase decide;

    @Test
    void startByPhone_isAnswered202WithoutABody_andABadPhoneIs400() throws Exception {
        mockMvc.perform(body(post(PUBLIC + "/phone"), "{\"phone\":\"84912345678\"}"))
                .andExpect(status().isAccepted()).andExpect(content().string(""));
        verify(start).execute("84912345678");
        mockMvc.perform(body(post(PUBLIC + "/phone"), "{\"phone\":\"0912345678\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void confirmPhone_returnsTheTicket_andARefusedCodeIs400() throws Exception {
        String request = "{\"phone\":\"84912345678\",\"code\":\"123456\",\"newEmail\":\"new@example.com\"}";
        when(confirmPhone.execute("84912345678", "123456", "new@example.com"))
                .thenReturn(new RecoveryTicketResponse(ID, Instant.parse("2026-12-31T03:10:00Z")));

        String response = mockMvc.perform(body(post(PUBLIC + "/phone/confirm"), request))
                .andExpect(status().isAccepted()).andReturn().getResponse().getContentAsString();
        FrozenSchemas.assertApi("RecoveryTicket", json.readTree(response));

        when(confirmPhone.execute(anyString(), anyString(), anyString())).thenThrow(new RecoveryCodeRejectedException());
        mockMvc.perform(body(post(PUBLIC + "/phone/confirm"), request)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VERIFICATION_CODE_INVALID"));
    }

    @Test
    void confirmEmail_is200() throws Exception {
        mockMvc.perform(body(post(PUBLIC + "/email/confirm"), "{\"ticketId\":\"" + ID + "\",\"code\":\"123456\"}"))
                .andExpect(status().isOk());
        verify(confirmEmail).execute(ID, "123456");
    }

    @Test
    void submit_readsTheForm_andAnswers202WithoutABody() throws Exception {
        mockMvc.perform(multipart(PUBLIC + "/requests")
                        .file(new MockMultipartFile("idDocument", "id.png", "image/png", new byte[]{1, 2}))
                        .param("accountEmailOrPhone", "old@example.com").param("fullName", "Tran Thi Lan")
                        .param("idNumber", "012345678901").param("newEmail", "new@example.com")
                        .param("newPhone", "84987654321")
                        .header("X-Gateway-Secret", "test-gateway-secret"))
                .andExpect(status().isAccepted()).andExpect(content().string(""));

        ArgumentCaptor<AccountRecoverySubmission> form = ArgumentCaptor.forClass(AccountRecoverySubmission.class);
        verify(submit).execute(form.capture());
        assertThat(form.getValue().idNumber()).isEqualTo("012345678901");
        assertThat(form.getValue().idDocument().size()).isEqualTo(2);
        assertThat(form.getValue().businessRegistration()).isNull();
    }

    @Test
    void submit_withoutTheIdDocument_is400() throws Exception {
        mockMvc.perform(multipart(PUBLIC + "/requests")
                        .param("accountEmailOrPhone", "old@example.com").param("fullName", "Tran Thi Lan")
                        .param("idNumber", "012345678901").param("newEmail", "new@example.com")
                        .param("newPhone", "84987654321")
                        .header("X-Gateway-Secret", "test-gateway-secret"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(submit);
    }

    @Test
    void objection_is204_andAnUnknownTokenIs404() throws Exception {
        String request = "{\"token\":\"" + TOKEN + "\"}";
        mockMvc.perform(body(post(PUBLIC + "/requests/" + ID + "/objection"), request))
                .andExpect(status().isNoContent());
        doThrow(new AccountRecoveryNotFoundException(ID)).when(object).execute(ID, TOKEN);
        mockMvc.perform(body(post(PUBLIC + "/requests/" + ID + "/objection"), request))
                .andExpect(status().isNotFound());
        mockMvc.perform(body(post(PUBLIC + "/requests/" + ID + "/objection"), "{\"token\":\"short\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void operatorListsAndDecides_asTheContractSays() throws Exception {
        when(list.execute(AccountRecoveryStatus.SUBMITTED, 0, 20))
                .thenReturn(new PageResult<>(List.of(view(AccountRecoveryStatus.SUBMITTED)), 0, 20, 1));
        String page = mockMvc.perform(as("OPERATOR", get(ADMIN + "?status=SUBMITTED")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        FrozenSchemas.assertApi("AccountRecoveryRequestPage", json.readTree(page));

        when(decide.execute(any())).thenReturn(view(AccountRecoveryStatus.WAITING));
        String decided = mockMvc.perform(decision("APPROVE", "Papers match, called the old phone"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        FrozenSchemas.assertApi("AccountRecoveryRequestView", json.readTree(decided));
        ArgumentCaptor<DecideAccountRecoveryCommand> command =
                ArgumentCaptor.forClass(DecideAccountRecoveryCommand.class);
        verify(decide).execute(command.capture());
        assertThat(command.getValue().actorId()).isEqualTo("staff-1");
        assertThat(command.getValue().approve()).isTrue();
    }

    @Test
    void decision_conflictIs409WithItsCode_andAShortReasonIs400() throws Exception {
        when(decide.execute(any())).thenThrow(new AccountRecoveryConflictException(
                AccountRecoveryConflictException.ALREADY_PENDING, "another request"));
        mockMvc.perform(decision("APPROVE", "Papers match, called the old phone")).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RECOVERY_ALREADY_PENDING"));
        mockMvc.perform(decision("REJECT", "no")).andExpect(status().isBadRequest());
    }

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "BUYER", "SELLER", "INSPECTOR", "ARBITRATOR"})
    void onlyAnOperatorSeesTheQueue(String role) throws Exception {
        mockMvc.perform(as(role, get(ADMIN))).andExpect(status().isForbidden());
        verifyNoInteractions(list);
    }

    private static MockHttpServletRequestBuilder decision(String decision, String reason) {
        return identity("OPERATOR", body(post(ADMIN + "/" + ID + "/decision"),
                "{\"decision\":\"" + decision + "\",\"reason\":\"" + reason + "\"}"))
                .header("Idempotency-Key", "0b5e6c3a-1d2f-4e5a-8b9c-0d1e2f3a4b5c");
    }

    private static AccountRecoveryRequestResponse view(AccountRecoveryStatus status) {
        return new AccountRecoveryRequestResponse(ID, null, status, Instant.parse("2026-12-30T03:00:00Z"), null, null);
    }

    private static MockHttpServletRequestBuilder body(MockHttpServletRequestBuilder request, String body) {
        return request.header("X-Gateway-Secret", "test-gateway-secret").contentType(MediaType.APPLICATION_JSON)
                .content(body);
    }

    private static MockHttpServletRequestBuilder as(String role, MockHttpServletRequestBuilder request) {
        return identity(role, request.header("X-Gateway-Secret", "test-gateway-secret"));
    }

    private static MockHttpServletRequestBuilder identity(String role, MockHttpServletRequestBuilder request) {
        return request.header("X-User-Id", "staff-1").header("X-User-Role", role);
    }
}
