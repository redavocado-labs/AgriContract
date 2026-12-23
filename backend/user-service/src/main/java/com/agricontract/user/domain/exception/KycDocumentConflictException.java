package com.agricontract.user.domain.exception;

import lombok.Getter;

// 409 on a KYC document. reason is the stable machine-readable code of the contract.
@Getter
public class KycDocumentConflictException extends RuntimeException {
    public static final String PROFILE_VERIFIED = "PROFILE_VERIFIED";
    public static final String LIMIT_REACHED = "KYC_DOCUMENT_LIMIT_REACHED";
    public static final String DOCUMENTS_MISSING = "KYC_DOCUMENTS_MISSING";
    public static final String FILE_NOT_READY = "FILE_NOT_READY";
    public static final String FILE_REJECTED = "FILE_REJECTED";
    public static final String LEGAL_HOLD = "LEGAL_HOLD_ACTIVE";
    public static final String DOCUMENT_IN_USE = "DOCUMENT_IN_USE";

    private final String reason;

    public KycDocumentConflictException(String reason, String message) {
        super(message);
        this.reason = reason;
    }
}
