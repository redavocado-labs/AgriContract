package com.agricontract.user.domain.exception;

import lombok.Getter;

// 409: the phone verification request cannot go ahead in the current state. reason is a stable machine-readable code;
// the code-state reasons are the same as for email (EmailVerificationConflictException).
@Getter
public class PhoneVerificationConflictException extends RuntimeException {
    // No self-service phone change (D141): an account with a verified phone changes it only by the document flow.
    public static final String ALREADY_VERIFIED = "PHONE_ALREADY_VERIFIED";
    public static final String RESEND_TOO_SOON = EmailVerificationConflictException.RESEND_TOO_SOON;
    public static final String NOT_REQUESTED = EmailVerificationConflictException.NOT_REQUESTED;
    public static final String EXPIRED = EmailVerificationConflictException.EXPIRED;
    public static final String ATTEMPTS_EXHAUSTED = EmailVerificationConflictException.ATTEMPTS_EXHAUSTED;

    // startRecoveryContacts: 5 codes already went to this number today (D183).
    public static final String DAILY_LIMIT = "VERIFICATION_DAILY_LIMIT";

    private final String reason;

    public PhoneVerificationConflictException(String reason, String message) {
        super(reason + ": " + message);
        this.reason = reason;
    }
}
