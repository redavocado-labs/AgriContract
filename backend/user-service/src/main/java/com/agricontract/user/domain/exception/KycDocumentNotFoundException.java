package com.agricontract.user.domain.exception;

// 404: no such document of this profile. Another user's document answers the same, so ids cannot be probed.
public class KycDocumentNotFoundException extends RuntimeException {
    public KycDocumentNotFoundException(String documentId) {
        super("KYC document not found: " + documentId);
    }
}
