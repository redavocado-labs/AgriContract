package com.agricontract.user.infrastructure.web;

import com.agricontract.user.application.dto.BankAccountNameLookupResult;
import com.agricontract.user.application.exception.BankAccountNotFoundException;
import com.agricontract.user.application.exception.DependencyUnavailableException;
import com.agricontract.user.application.dto.ApproveOrganizationReviewCommand;
import com.agricontract.user.application.dto.OrganizationApplicationReceipt;
import com.agricontract.user.application.dto.SubmitOrganizationApplicationCommand;
import com.agricontract.user.application.usecase.AddOrganizationApplicationDocumentsUseCase;
import com.agricontract.user.application.usecase.ApproveOrganizationReviewUseCase;
import com.agricontract.user.application.usecase.GetMyOrganizationUseCase;
import com.agricontract.user.application.usecase.GetOrganizationReviewUseCase;
import com.agricontract.user.application.usecase.GetPublicOrganizationUseCase;
import com.agricontract.user.application.usecase.ListMyOrganizationApplicationsUseCase;
import com.agricontract.user.application.usecase.LookupBankAccountNameUseCase;
import com.agricontract.user.application.usecase.ListOrganizationReviewsUseCase;
import com.agricontract.user.application.usecase.ProposeOrganizationReviewDecisionUseCase;
import com.agricontract.user.application.usecase.SubmitOrganizationApplicationUseCase;
import com.agricontract.user.application.usecase.SubmitRepresentativeChangeUseCase;
import com.agricontract.user.application.usecase.DownloadOrganizationReviewDocumentUseCase;
import com.agricontract.user.application.usecase.SuspendOrganizationMemberEmergencyUseCase;
import com.agricontract.user.domain.exception.OrganizationNotFoundException;
import com.agricontract.user.domain.exception.OrganizationReviewConflictException;
import com.agricontract.user.domain.exception.TradingRoleMismatchException;
import com.agricontract.user.domain.model.vo.ApplicantCapacity;
import com.agricontract.user.infrastructure.config.SecurityConfig;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// Organization endpoints (#836): roles, the applicant from the principal, the uniform 202 and the error codes.
@WebMvcTest({OrganizationController.class, AdminOrganizationController.class})
@Import(SecurityConfig.class)
@TestPropertySource(properties = {
        "gateway.internal-secret=test-gateway-secret",
        "service.internal-secret=test-internal-secret"
})
class OrganizationControllerTest {

    private static final String KEY = "0b5e6c3a-1d2f-4e5a-8b9c-0d1e2f3a4b5c";
    private static final String REVIEW_ID = "6f1c1d52-0e1b-4d7a-9c1e-1b2c3d4e5f60";
    private static final String DOC = "1a2b3c4d-1111-4222-8333-444455556666";
    private static final String REPRESENTATIVE_BODY = """
            {"taxCode":"0312345678","organizationType":"ENTERPRISE","tradingRole":"SELLER",
             "applicantCapacity":"LEGAL_REPRESENTATIVE","documentIds":["%s"],"confirmedTaxLookup":true,
             "bankAccount":{"bankCode":"VCB","accountNumber":"0011234567"},"confirmedBankAccount":true}
            """.formatted(DOC);

    @Autowired private MockMvc mockMvc;

    @MockBean private SubmitOrganizationApplicationUseCase submit;
    @MockBean private ListMyOrganizationApplicationsUseCase listMine;
    @MockBean private AddOrganizationApplicationDocumentsUseCase addDocuments;
    @MockBean private GetMyOrganizationUseCase myOrganization;
    @MockBean private GetPublicOrganizationUseCase publicOrganization;
    @MockBean private ListOrganizationReviewsUseCase listReviews;
    @MockBean private GetOrganizationReviewUseCase getReview;
    @MockBean private ProposeOrganizationReviewDecisionUseCase propose;
    @MockBean private ApproveOrganizationReviewUseCase approve;
    @MockBean private SubmitRepresentativeChangeUseCase representativeChange;
    @MockBean private LookupBankAccountNameUseCase bankLookup;
    @MockBean private DownloadOrganizationReviewDocumentUseCase download;
    @MockBean private SuspendOrganizationMemberEmergencyUseCase suspend;

    private MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder request, String userId, String roles) {
        return request.header("X-Gateway-Secret", "test-gateway-secret").header("X-User-Id", userId)
                .header("X-User-Role", roles);
    }

    @Test
    void submit_answers202WithTheFixedMessage_forThePrincipal() throws Exception {
        when(submit.execute(any())).thenReturn(OrganizationApplicationReceipt.of("app-1"));

        mockMvc.perform(as(post("/api/v1/organizations/applications"), "seller-1", "SELLER")
                        .header("Idempotency-Key", KEY).contentType(MediaType.APPLICATION_JSON)
                        .content(REPRESENTATIVE_BODY))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.applicationId").value("app-1"))
                .andExpect(jsonPath("$.message")
                        .value("Đã nhận yêu cầu. Bạn có thể theo dõi tiến độ trong hồ sơ cá nhân."));

        ArgumentCaptor<SubmitOrganizationApplicationCommand> command =
                ArgumentCaptor.forClass(SubmitOrganizationApplicationCommand.class);
        verify(submit).execute(command.capture());
        assertThat(command.getValue().actorId()).isEqualTo("seller-1");
        assertThat(command.getValue().applicantCapacity()).isEqualTo(ApplicantCapacity.LEGAL_REPRESENTATIVE);
        assertThat(command.getValue().bankAccountNumber()).isEqualTo("0011234567");
    }

    @Test
    void submit_representativeContactMustBeAnEmail_andUnknownFieldsAreRefused() throws Exception {
        String phone = REPRESENTATIVE_BODY.replace("\"applicantCapacity\":\"LEGAL_REPRESENTATIVE\"",
                "\"applicantCapacity\":\"AUTHORIZED_PERSON\",\"legalRepresentative\":"
                        + "{\"fullName\":\"Hùng\",\"contact\":\"0901234567\"}");
        mockMvc.perform(as(post("/api/v1/organizations/applications"), "seller-1", "SELLER")
                        .header("Idempotency-Key", KEY).contentType(MediaType.APPLICATION_JSON).content(phone))
                .andExpect(status().isBadRequest());
        mockMvc.perform(as(post("/api/v1/organizations/applications"), "seller-1", "SELLER")
                        .header("Idempotency-Key", KEY).contentType(MediaType.APPLICATION_JSON)
                        .content(REPRESENTATIVE_BODY.replace("\"confirmedTaxLookup\":true",
                                "\"confirmedTaxLookup\":true,\"legalName\":\"X\"")))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(submit);
    }

    @Test
    void submit_roleMismatchIs403_andStaffCannotApply() throws Exception {
        when(submit.execute(any())).thenThrow(new TradingRoleMismatchException("tradingRole must equal SELLER"));
        mockMvc.perform(as(post("/api/v1/organizations/applications"), "seller-1", "SELLER")
                        .header("Idempotency-Key", KEY).contentType(MediaType.APPLICATION_JSON)
                        .content(REPRESENTATIVE_BODY))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("TRADING_ROLE_MISMATCH"));

        mockMvc.perform(as(post("/api/v1/organizations/applications"), "op-1", "OPERATOR")
                        .header("Idempotency-Key", KEY).contentType(MediaType.APPLICATION_JSON)
                        .content(REPRESENTATIVE_BODY))
                .andExpect(status().isForbidden());
    }

    @Test
    void reviewQueue_isOperatorOnly() throws Exception {
        mockMvc.perform(as(get("/api/v1/admin/organizations/reviews"), "seller-1", "SELLER"))
                .andExpect(status().isForbidden());
        mockMvc.perform(as(get("/api/v1/admin/organizations/reviews"), "arb-1", "ARBITRATOR"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(listReviews);
    }

    @Test
    void approval_sameOperatorAndCancelledProposal_are409WithTheirCodes() throws Exception {
        when(approve.execute(any()))
                .thenThrow(new OrganizationReviewConflictException("SAME_OPERATOR", "different OPERATOR"))
                .thenThrow(new OrganizationReviewConflictException("ORGANIZATION_REVIEW_STATE_CONFLICT",
                        "no proposal waiting"));
        String body = "{\"approve\":true}";

        mockMvc.perform(as(post("/api/v1/admin/organizations/reviews/" + REVIEW_ID + "/approval"), "op-1",
                        "OPERATOR").header("Idempotency-Key", KEY).contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("SAME_OPERATOR"));
        mockMvc.perform(as(post("/api/v1/admin/organizations/reviews/" + REVIEW_ID + "/approval"), "op-1",
                        "OPERATOR").header("Idempotency-Key", KEY).contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ORGANIZATION_REVIEW_STATE_CONFLICT"));

        ArgumentCaptor<ApproveOrganizationReviewCommand> command =
                ArgumentCaptor.forClass(ApproveOrganizationReviewCommand.class);
        verify(approve, org.mockito.Mockito.times(2)).execute(command.capture());
        assertThat(command.getValue().actorId()).isEqualTo("op-1");
        assertThat(command.getValue().reviewId()).isEqualTo(REVIEW_ID);
    }

    @Test
    void proposal_withoutChecksIs400() throws Exception {
        mockMvc.perform(as(post("/api/v1/admin/organizations/reviews/" + REVIEW_ID + "/proposal"), "op-1",
                        "OPERATOR").header("Idempotency-Key", KEY).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"outcome\":\"APPROVE\",\"checks\":[]}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(propose);
    }

    @Test
    void myOrganization_isNotFoundBeforeJoining_andThePublicPageIsForTradersAndStaffReaders() throws Exception {
        when(myOrganization.execute("buyer-1")).thenThrow(OrganizationNotFoundException.organization("of buyer-1"));
        mockMvc.perform(as(get("/api/v1/organizations/me"), "buyer-1", "BUYER"))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("ORGANIZATION_NOT_FOUND"));

        mockMvc.perform(as(get("/api/v1/organizations/" + REVIEW_ID), "insp-1", "INSPECTOR"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(publicOrganization);
    }

    @Test
    void emergencySuspension_isOperatorOnly_andAnswers204() throws Exception {
        String path = "/api/v1/admin/organizations/" + REVIEW_ID + "/members/member-1/emergency-suspension";
        String body = "{\"reviewId\":\"" + REVIEW_ID + "\",\"reason\":\"Công văn thu hồi ngày 22/12\"}";

        mockMvc.perform(as(post(path), "op-1", "OPERATOR").header("Idempotency-Key", KEY)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isNoContent());
        mockMvc.perform(as(post(path), "seller-1", "SELLER").header("Idempotency-Key", KEY)
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
        verify(suspend).execute(any());
    }

    @Test
    void representativeChange_isForTraders_andTheContactMustBeAnEmail() throws Exception {
        mockMvc.perform(as(post("/api/v1/organizations/me/representative-changes"), "buyer-1", "BUYER")
                        .header("Idempotency-Key", KEY).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"newRepresentativeName\":\"Lan\",\"newRepresentativeContact\":\"0901234567\","
                                + "\"documentIds\":[\"" + DOC + "\"]}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(representativeChange);
    }

    @Test
    void bankAccountLookup_answersTheHolderName_andIsForTraders() throws Exception {
        String body = "{\"bankAccount\":{\"bankCode\":\"VCB\",\"accountNumber\":\"0011234567\"},"
                + "\"taxCode\":\"0312345678\"}";
        when(bankLookup.execute("seller-1", "0312345678", "VCB", "0011234567"))
                .thenReturn(new BankAccountNameLookupResult("VCB", "******4567", "HTX CA PHE", true));

        mockMvc.perform(as(post("/api/v1/organizations/bank-account-lookup"), "seller-1", "SELLER")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.maskedAccountNumber").value("******4567"))
                .andExpect(jsonPath("$.accountHolderName").value("HTX CA PHE"))
                .andExpect(jsonPath("$.matchesLegalName").value(true));
        mockMvc.perform(as(post("/api/v1/organizations/bank-account-lookup"), "op-1", "OPERATOR")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isForbidden());
        mockMvc.perform(as(post("/api/v1/organizations/bank-account-lookup"), "seller-1", "SELLER")
                        .contentType(MediaType.APPLICATION_JSON).content(body.replace("0011234567", "12-34")))
                .andExpect(status().isBadRequest());
    }

    @Test
    void bankAccountLookup_unknownAccountIs404_andNoAnswerFromTheBankIs503() throws Exception {
        String body = "{\"bankAccount\":{\"bankCode\":\"VCB\",\"accountNumber\":\"0011234567\"},"
                + "\"taxCode\":\"0312345678\"}";
        when(bankLookup.execute(any(), any(), any(), any())).thenThrow(new BankAccountNotFoundException())
                .thenThrow(new DependencyUnavailableException("bank-service down"));

        mockMvc.perform(as(post("/api/v1/organizations/bank-account-lookup"), "seller-1", "SELLER")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("ACCOUNT_NOT_FOUND"));
        mockMvc.perform(as(post("/api/v1/organizations/bank-account-lookup"), "seller-1", "SELLER")
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("DEPENDENCY_UNAVAILABLE"));
    }
}
