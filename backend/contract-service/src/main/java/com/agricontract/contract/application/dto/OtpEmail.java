package com.agricontract.contract.application.dto;

import java.time.Instant;

/**
 * One OTP email to hand to notification-service (OtpEmailRequest). requestId is the challenge's otpId, so a
 * repeated call for the same challenge never sends a second email. The code is kept out of toString.
 */
public record OtpEmail(String requestId, String recipientUserId, String recipientEmail, String contractId,
                       String otpCode, String signedContentHash, Instant expiresAt, String purpose) {

    /** OtpEmailRequest.purpose (golden-flow-api, D42): absent means SIGN_CONTRACT, so signing sends none. */
    public static final String CANCEL_ACTIVATION = "CANCEL_ACTIVATION";
    /** D57: the code confirms a concession that ends a milestone dispute. */
    public static final String CONCEDE_DISPUTE = "CONCEDE_DISPUTE";
    /** D57: the code confirms a settlement proposal or acceptance for a milestone dispute. */
    public static final String SETTLE_DISPUTE = "SETTLE_DISPUTE";
    // D137: CONFIRM_MUTUAL_TERMINATION and TERMINATE_FOR_BREACH are sent as the name of their ConsentActionType.

    /** A signing code: no purpose on the wire, exactly as before D42. */
    public OtpEmail(String requestId, String recipientUserId, String recipientEmail, String contractId,
                    String otpCode, String signedContentHash, Instant expiresAt) {
        this(requestId, recipientUserId, recipientEmail, contractId, otpCode, signedContentHash, expiresAt, null);
    }
    @Override
    public String toString() {
        return "OtpEmail[requestId=" + requestId + ", contractId=" + contractId + "]";
    }
}
