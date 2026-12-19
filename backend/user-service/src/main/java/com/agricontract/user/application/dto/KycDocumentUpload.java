package com.agricontract.user.application.dto;

import com.agricontract.user.domain.model.vo.KycDocumentType;

import java.io.InputStream;

// uploadMyKycDocument: the raw body and its headers, checked by the use case. contentLength is -1 when absent.
public record KycDocumentUpload(String userId, KycDocumentType type, String idempotencyKey, String contentType,
                                long contentLength, InputStream body) {
}
