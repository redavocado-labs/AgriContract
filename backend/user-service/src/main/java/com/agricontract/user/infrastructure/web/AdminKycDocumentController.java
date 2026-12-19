package com.agricontract.user.infrastructure.web;

import com.agricontract.user.application.dto.KycDocumentReadCommand;
import com.agricontract.user.application.dto.KycDocumentResponse;
import com.agricontract.user.application.usecase.DownloadKycDocumentForReviewUseCase;
import com.agricontract.user.application.usecase.ListKycDocumentsForReviewUseCase;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

// OPERATOR reads of a profile's KYC documents (#748), restricted and read-audited like the KYC profile (#155). The
// role is enforced in SecurityConfig; the actor is the authenticated principal.
@RestController
@RequestMapping("/api/v1/admin/users/{userId}/kyc-documents")
@RequiredArgsConstructor
public class AdminKycDocumentController {

    private final ListKycDocumentsForReviewUseCase listKycDocumentsForReviewUseCase;
    private final DownloadKycDocumentForReviewUseCase downloadKycDocumentForReviewUseCase;

    @GetMapping
    public ResponseEntity<List<KycDocumentResponse>> listKycDocumentsForReview(@PathVariable String userId,
                                                                               Authentication authentication) {
        return ResponseEntity.ok(listKycDocumentsForReviewUseCase.execute(new KycDocumentReadCommand(userId, null,
                authentication.getName(), StaffRoles.of(authentication))));
    }

    @GetMapping("/{documentId}")
    public ResponseEntity<InputStreamResource> downloadKycDocument(@PathVariable String userId,
                                                                   @PathVariable String documentId,
                                                                   Authentication authentication) {
        return KycDocumentResponses.file(downloadKycDocumentForReviewUseCase.execute(new KycDocumentReadCommand(
                userId, documentId, authentication.getName(), StaffRoles.of(authentication))));
    }
}
