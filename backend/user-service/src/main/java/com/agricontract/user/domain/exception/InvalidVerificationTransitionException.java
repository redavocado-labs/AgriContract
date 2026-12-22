package com.agricontract.user.domain.exception;

import com.agricontract.user.domain.model.vo.VerificationStatus;

public class InvalidVerificationTransitionException extends RuntimeException {
    public InvalidVerificationTransitionException(String action, VerificationStatus currentStatus) {
        super("Cannot " + action + " from status: " + currentStatus);
    }

    private InvalidVerificationTransitionException(String message) {
        super(message);
    }

    // D45: verify/reject of a profile whose email is not verified, the same 409 VERIFICATION_STATE_CONFLICT.
    public static InvalidVerificationTransitionException emailNotVerified(String action) {
        return new InvalidVerificationTransitionException("Cannot " + action + " a profile whose email is not verified");
    }
}
