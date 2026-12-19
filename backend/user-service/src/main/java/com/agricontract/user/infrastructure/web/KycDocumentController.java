package com.agricontract.user.infrastructure.web;

import com.agricontract.user.application.dto.KycDocumentResponse;
import com.agricontract.user.application.dto.KycDocumentUpload;
import com.agricontract.user.application.exception.KycFileInvalidException;
import com.agricontract.user.application.usecase.DeleteMyKycDocumentUseCase;
import com.agricontract.user.application.usecase.DownloadMyKycDocumentUseCase;
import com.agricontract.user.application.usecase.ListMyKycDocumentsUseCase;
import com.agricontract.user.application.usecase.ResubmitKycUseCase;
import com.agricontract.user.application.usecase.UploadKycDocumentUseCase;
import com.agricontract.user.domain.model.vo.KycDocumentType;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.util.List;

/**
 * The caller's own KYC documents (#748, supplementary-services-api.yaml). BUYER or SELLER only (SecurityConfig); the
 * owner is always the authenticated principal. The upload is the raw JPEG/PNG/PDF body; type, Content-Type,
 * Content-Length and Idempotency-Key are checked by the use case, so a missing one is the contract's 400 rather than
 * Spring's 415.
 */
@RestController
@RequestMapping("/api/v1/users/me")
@RequiredArgsConstructor
public class KycDocumentController {

    private final ListMyKycDocumentsUseCase listMyKycDocumentsUseCase;
    private final UploadKycDocumentUseCase uploadKycDocumentUseCase;
    private final DownloadMyKycDocumentUseCase downloadMyKycDocumentUseCase;
    private final DeleteMyKycDocumentUseCase deleteMyKycDocumentUseCase;
    private final ResubmitKycUseCase resubmitKycUseCase;

    @GetMapping("/kyc-documents")
    public ResponseEntity<List<KycDocumentResponse>> listMyKycDocuments(@AuthenticationPrincipal String userId) {
        return ResponseEntity.ok(listMyKycDocumentsUseCase.execute(userId));
    }

    @PostMapping("/kyc-documents")
    public ResponseEntity<KycDocumentResponse> uploadMyKycDocument(
            @RequestParam(value = "type", required = false) String type,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @RequestHeader(value = HttpHeaders.CONTENT_TYPE, required = false) String contentType,
            HttpServletRequest request,
            @AuthenticationPrincipal String userId) throws IOException {
        KycDocumentResponse document = uploadKycDocumentUseCase.execute(new KycDocumentUpload(userId, parse(type),
                idempotencyKey, contentType, request.getContentLengthLong(), request.getInputStream()));
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(document);
    }

    @GetMapping("/kyc-documents/{documentId}")
    public ResponseEntity<InputStreamResource> downloadMyKycDocument(@PathVariable String documentId,
                                                                     @AuthenticationPrincipal String userId) {
        return KycDocumentResponses.file(downloadMyKycDocumentUseCase.execute(userId, documentId));
    }

    @DeleteMapping("/kyc-documents/{documentId}")
    public ResponseEntity<Void> deleteMyKycDocument(@PathVariable String documentId,
                                                    @AuthenticationPrincipal String userId) {
        deleteMyKycDocumentUseCase.execute(userId, documentId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/kyc/resubmit")
    public ResponseEntity<Void> resubmitMyKyc(
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @AuthenticationPrincipal String userId) {
        resubmitKycUseCase.execute(userId, idempotencyKey);
        return ResponseEntity.noContent().build();
    }

    private static KycDocumentType parse(String type) {
        if (type != null) {
            for (KycDocumentType candidate : KycDocumentType.values()) {
                if (candidate.name().equals(type)) {
                    return candidate;
                }
            }
        }
        throw new KycFileInvalidException("type must be BUSINESS_LICENSE, AUTHORIZATION_LETTER or OTHER");
    }
}
