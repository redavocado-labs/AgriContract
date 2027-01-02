package com.agricontract.user.domain.exception;

import lombok.Getter;

// 409 on the OPERATOR's decision. reason is a stable machine-readable code.
@Getter
public class AccountRecoveryConflictException extends RuntimeException {
    public static final String STATE_CONFLICT = "ACCOUNT_RECOVERY_STATE_CONFLICT";
    public static final String ACCOUNT_NOT_MATCHED = "RECOVERY_ACCOUNT_NOT_MATCHED";
    public static final String ALREADY_PENDING = "RECOVERY_ALREADY_PENDING";

    private final String reason;

    public AccountRecoveryConflictException(String reason, String message) {
        super(reason + ": " + message);
        this.reason = reason;
    }
}
