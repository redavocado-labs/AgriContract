package com.agricontract.user.domain.exception;

import lombok.Getter;

// 409 on setConsent (design §12, #851): the caller reads the statement again, or cannot do this at all.
@Getter
public class ConsentConflictException extends RuntimeException {
    public static final String STATEMENT_OUTDATED = "CONSENT_STATEMENT_OUTDATED";
    public static final String CONTENT_MISMATCH = "CONSENT_CONTENT_MISMATCH";
    public static final String NOT_WITHDRAWABLE = "CONSENT_NOT_WITHDRAWABLE";

    private final String reason;

    public ConsentConflictException(String reason, String message) {
        super(message);
        this.reason = reason;
    }
}
