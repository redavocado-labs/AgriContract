package com.agricontract.user.domain.exception;

// 400 on the public recovery steps. One answer for an unknown phone or ticket, a wrong, expired or used-up code, so the
// response never tells whether a phone belongs to an account.
public class RecoveryCodeRejectedException extends RuntimeException {
    public static final String REASON = "VERIFICATION_CODE_INVALID";

    public RecoveryCodeRejectedException() {
        super(REASON + ": the code is wrong or no longer valid");
    }
}
