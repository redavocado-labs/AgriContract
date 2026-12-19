package com.agricontract.user.infrastructure.web;

import com.agricontract.user.application.dto.KycDocumentFile;
import com.agricontract.user.application.dto.KycDocumentReadCommand;
import com.agricontract.user.application.dto.KycDocumentResponse;
import com.agricontract.user.application.dto.KycDocumentUpload;
import com.agricontract.user.application.exception.FileServiceUnavailableException;
import com.agricontract.user.application.exception.KycFileInvalidException;
import com.agricontract.user.application.exception.KycFileTooLargeException;
import com.agricontract.user.application.usecase.DeleteMyKycDocumentUseCase;
import com.agricontract.user.application.usecase.DownloadKycDocumentForReviewUseCase;
import com.agricontract.user.application.usecase.DownloadMyKycDocumentUseCase;
import com.agricontract.user.application.usecase.ListKycDocumentsForReviewUseCase;
import com.agricontract.user.application.usecase.ListMyKycDocumentsUseCase;
import com.agricontract.user.application.usecase.ResubmitKycUseCase;
import com.agricontract.user.application.usecase.UploadKycDocumentUseCase;
import com.agricontract.user.domain.exception.KycDocumentConflictException;
import com.agricontract.user.domain.exception.KycDocumentNotFoundException;
import com.agricontract.user.domain.model.vo.KycDocumentStatus;
import com.agricontract.user.domain.model.vo.KycDocumentType;
import com.agricontract.user.infrastructure.config.SecurityConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.io.ByteArrayInputStream;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// KYC document endpoints (#748): roles, the owner from the principal, the file headers and the error envelope codes.
@WebMvcTest({KycDocumentController.class, AdminKycDocumentController.class})
@Import(SecurityConfig.class)
@TestPropertySource(properties = {
        "gateway.internal-secret=test-gateway-secret",
        "service.internal-secret=test-internal-secret"
})
class KycDocumentControllerTest {

    private static final String GATEWAY_SECRET = "test-gateway-secret";
    private static final String CALLER_ID = "seller-1";
    private static final String DOCUMENT_ID = "6f1c1d52-0e1b-4d7a-9c1e-1b2c3d4e5f60";
    private static final String KEY = "0b5e6c3a-1d2f-4e5a-8b9c-0d1e2f3a4b5c";
    private static final String MINE = "/api/v1/users/me/kyc-documents";
    private static final String REVIEW = "/api/v1/admin/users/" + CALLER_ID + "/kyc-documents";
    private static final byte[] PDF = "%PDF-1.4 test".getBytes();

    @Autowired private MockMvc mockMvc;

    @MockBean private ListMyKycDocumentsUseCase listMine;
    @MockBean private UploadKycDocumentUseCase upload;
    @MockBean private DownloadMyKycDocumentUseCase downloadMine;
    @MockBean private DeleteMyKycDocumentUseCase deleteMine;
    @MockBean private ResubmitKycUseCase resubmit;
    @MockBean private ListKycDocumentsForReviewUseCase listForReview;
    @MockBean private DownloadKycDocumentForReviewUseCase downloadForReview;

    private MockHttpServletRequestBuilder as(MockHttpServletRequestBuilder request, String userId, String roles) {
        return request.header("X-Gateway-Secret", GATEWAY_SECRET).header("X-User-Id", userId)
                .header("X-User-Role", roles);
    }

    private MockHttpServletRequestBuilder asSeller(MockHttpServletRequestBuilder request) {
        return as(request, CALLER_ID, "default-roles-agricontract,SELLER");
    }

    private static KycDocumentResponse document(KycDocumentStatus status) {
        return new KycDocumentResponse(DOCUMENT_ID, KycDocumentType.BUSINESS_LICENSE, "application/pdf", PDF.length,
                status, Instant.parse("2026-12-19T03:00:00Z"));
    }

    @Test
    void upload_passesTheRawBodyAndHeaders_ownerFromThePrincipal() throws Exception {
        when(upload.execute(any())).thenReturn(document(KycDocumentStatus.PROCESSING));

        mockMvc.perform(asSeller(post(MINE).param("type", "BUSINESS_LICENSE").header("Idempotency-Key", KEY)
                        .contentType("application/pdf").content(PDF)))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.documentId").value(DOCUMENT_ID))
                .andExpect(jsonPath("$.type").value("BUSINESS_LICENSE"))
                .andExpect(jsonPath("$.contentType").value("application/pdf"))
                .andExpect(jsonPath("$.sizeBytes").value(PDF.length))
                .andExpect(jsonPath("$.status").value("PROCESSING"))
                .andExpect(jsonPath("$.uploadedAt").value("2026-12-19T03:00:00Z"))
                .andExpect(jsonPath("$.fileName").doesNotExist());

        ArgumentCaptor<KycDocumentUpload> captor = ArgumentCaptor.forClass(KycDocumentUpload.class);
        verify(upload).execute(captor.capture());
        KycDocumentUpload sent = captor.getValue();
        assertThat(sent.userId()).isEqualTo(CALLER_ID);
        assertThat(sent.type()).isEqualTo(KycDocumentType.BUSINESS_LICENSE);
        assertThat(sent.idempotencyKey()).isEqualTo(KEY);
        assertThat(sent.contentType()).startsWith("application/pdf");
        assertThat(sent.contentLength()).isEqualTo(PDF.length);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "business_license", "LEGAL_REP_ID"})
    void upload_unknownType_is400(String type) throws Exception {
        mockMvc.perform(asSeller(post(MINE).param("type", type).header("Idempotency-Key", KEY)
                        .contentType("application/pdf").content(PDF)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
        verifyNoInteractions(upload);
    }

    @Test
    void upload_errorCodes() throws Exception {
        when(upload.execute(any()))
                .thenThrow(new KycFileTooLargeException())
                .thenThrow(new KycFileInvalidException("Content-Type"))
                .thenThrow(new KycDocumentConflictException(KycDocumentConflictException.PROFILE_VERIFIED, "x"))
                .thenThrow(new KycDocumentConflictException(KycDocumentConflictException.LIMIT_REACHED, "x"))
                .thenThrow(new FileServiceUnavailableException("down"));
        String[][] expected = {{"413", "FILE_TOO_LARGE"}, {"400", "VALIDATION_FAILED"}, {"409", "PROFILE_VERIFIED"},
                {"409", "KYC_DOCUMENT_LIMIT_REACHED"}, {"503", "FILE_SERVICE_UNAVAILABLE"}};
        for (String[] e : expected) {
            mockMvc.perform(asSeller(post(MINE).param("type", "OTHER").header("Idempotency-Key", KEY)
                            .contentType("image/png").content(PDF)))
                    .andExpect(status().is(Integer.parseInt(e[0])))
                    .andExpect(jsonPath("$.code").value(e[1]));
        }
    }

    @Test
    void ownEndpoints_areForBuyersAndSellersOnly() throws Exception {
        mockMvc.perform(as(get(MINE), "operator-1", "OPERATOR")).andExpect(status().isForbidden());
        mockMvc.perform(as(delete(MINE + "/" + DOCUMENT_ID), "operator-1", "OPERATOR"))
                .andExpect(status().isForbidden());
        mockMvc.perform(as(post("/api/v1/users/me/kyc/resubmit"), "admin-1", "ADMIN"))
                .andExpect(status().isForbidden());
        mockMvc.perform(get(MINE).header("X-Gateway-Secret", GATEWAY_SECRET)).andExpect(status().isUnauthorized());
        mockMvc.perform(delete(MINE + "/" + DOCUMENT_ID).header("X-Gateway-Secret", GATEWAY_SECRET))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(listMine, deleteMine, resubmit);

        when(listMine.execute("buyer-1")).thenReturn(List.of());
        mockMvc.perform(as(get(MINE), "buyer-1", "BUYER")).andExpect(status().isOk());
    }

    @Test
    void list_returnsTheCallersDocuments() throws Exception {
        when(listMine.execute(CALLER_ID)).thenReturn(List.of(document(KycDocumentStatus.READY)));

        mockMvc.perform(asSeller(get(MINE)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].documentId").value(DOCUMENT_ID))
                .andExpect(jsonPath("$[0].status").value("READY"));
    }

    @Test
    void download_streamsTheFileWithPrivateHeaders() throws Exception {
        when(downloadMine.execute(CALLER_ID, DOCUMENT_ID)).thenReturn(new KycDocumentFile(
                "business-license-" + DOCUMENT_ID + ".pdf", "application/pdf", PDF.length,
                new ByteArrayInputStream(PDF)));

        mockMvc.perform(asSeller(get(MINE + "/" + DOCUMENT_ID)))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "application/pdf"))
                .andExpect(header().string("Content-Length", String.valueOf(PDF.length)))
                .andExpect(header().string("Content-Disposition",
                        "attachment; filename=\"business-license-" + DOCUMENT_ID + ".pdf\""))
                .andExpect(header().string("Cache-Control", "private, no-store"))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(content().bytes(PDF));
    }

    @Test
    void download_errorCodes() throws Exception {
        when(downloadMine.execute(CALLER_ID, DOCUMENT_ID))
                .thenThrow(new KycDocumentConflictException(KycDocumentConflictException.FILE_NOT_READY, "x"))
                .thenThrow(new KycDocumentConflictException(KycDocumentConflictException.FILE_REJECTED, "x"))
                .thenThrow(new KycDocumentNotFoundException(DOCUMENT_ID));
        mockMvc.perform(asSeller(get(MINE + "/" + DOCUMENT_ID)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("FILE_NOT_READY"));
        mockMvc.perform(asSeller(get(MINE + "/" + DOCUMENT_ID)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("FILE_REJECTED"));
        mockMvc.perform(asSeller(get(MINE + "/" + DOCUMENT_ID)))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("KYC_DOCUMENT_NOT_FOUND"));
    }

    @Test
    void delete_is204_or409WhenVerified() throws Exception {
        mockMvc.perform(asSeller(delete(MINE + "/" + DOCUMENT_ID))).andExpect(status().isNoContent());
        verify(deleteMine).execute(CALLER_ID, DOCUMENT_ID);

        doThrow(new KycDocumentConflictException(KycDocumentConflictException.PROFILE_VERIFIED, "x"))
                .when(deleteMine).execute(CALLER_ID, DOCUMENT_ID);
        mockMvc.perform(asSeller(delete(MINE + "/" + DOCUMENT_ID)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("PROFILE_VERIFIED"));
    }

    @Test
    void resubmit_is204_withTheKey() throws Exception {
        mockMvc.perform(asSeller(post("/api/v1/users/me/kyc/resubmit").header("Idempotency-Key", KEY)))
                .andExpect(status().isNoContent());
        verify(resubmit).execute(CALLER_ID, KEY);

        doThrow(new KycDocumentConflictException(KycDocumentConflictException.DOCUMENTS_MISSING, "x"))
                .when(resubmit).execute(CALLER_ID, KEY);
        mockMvc.perform(asSeller(post("/api/v1/users/me/kyc/resubmit").header("Idempotency-Key", KEY)))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("KYC_DOCUMENTS_MISSING"));
    }

    @Test
    void review_isForOperatorsOnly_andCarriesTheActor() throws Exception {
        for (String roles : new String[] {"SELLER", "ADMIN", "ARBITRATOR"}) {
            mockMvc.perform(as(get(REVIEW), "someone", roles)).andExpect(status().isForbidden());
            mockMvc.perform(as(get(REVIEW + "/" + DOCUMENT_ID), "someone", roles)).andExpect(status().isForbidden());
        }
        verifyNoInteractions(listForReview, downloadForReview);

        when(listForReview.execute(any())).thenReturn(List.of(document(KycDocumentStatus.READY)));
        mockMvc.perform(as(get(REVIEW), "operator-1", "default-roles-agricontract,OPERATOR"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].documentId").value(DOCUMENT_ID));
        verify(listForReview).execute(new KycDocumentReadCommand(CALLER_ID, null, "operator-1", "OPERATOR"));
    }

    @Test
    void reviewDownload_streamsTheFile() throws Exception {
        when(downloadForReview.execute(new KycDocumentReadCommand(CALLER_ID, DOCUMENT_ID, "operator-1", "OPERATOR")))
                .thenReturn(new KycDocumentFile("other-" + DOCUMENT_ID + ".png", "image/png", PDF.length,
                        new ByteArrayInputStream(PDF)));

        mockMvc.perform(as(get(REVIEW + "/" + DOCUMENT_ID), "operator-1", "OPERATOR"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "image/png"))
                .andExpect(header().string("Cache-Control", "private, no-store"))
                .andExpect(content().bytes(PDF));
        verify(downloadMine, never()).execute(any(), any());
    }
}
