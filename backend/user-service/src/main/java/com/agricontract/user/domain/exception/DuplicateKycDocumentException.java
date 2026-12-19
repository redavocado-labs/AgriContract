package com.agricontract.user.domain.exception;

// A concurrent upload with the same Idempotency-Key recorded its document first.
public class DuplicateKycDocumentException extends RuntimeException {
    public DuplicateKycDocumentException(String documentId) {
        super("KYC document already recorded: " + documentId);
    }
}
