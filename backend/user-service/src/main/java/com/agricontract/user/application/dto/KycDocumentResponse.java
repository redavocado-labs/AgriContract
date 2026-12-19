package com.agricontract.user.application.dto;

import com.agricontract.user.domain.model.KycDocument;
import com.agricontract.user.domain.model.vo.KycDocumentStatus;
import com.agricontract.user.domain.model.vo.KycDocumentType;

import java.time.Instant;

// KycDocument (supplementary-services-api.yaml). fileName is optional in the contract and the raw upload carries
// none, so it is left out.
public record KycDocumentResponse(String documentId, KycDocumentType type, String contentType, long sizeBytes,
                                  KycDocumentStatus status, Instant uploadedAt) {

    public static KycDocumentResponse from(KycDocument document) {
        return new KycDocumentResponse(document.getDocumentId(), document.getType(), document.getContentType(),
                document.getSizeBytes(), document.getStatus(), document.getUploadedAt());
    }
}
