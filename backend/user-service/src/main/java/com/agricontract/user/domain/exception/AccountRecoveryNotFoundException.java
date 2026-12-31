package com.agricontract.user.domain.exception;

// 404: no such request, or a "Not me" token that is not this request's (the two look the same to the caller).
public class AccountRecoveryNotFoundException extends RuntimeException {
    public static final String CODE = "ACCOUNT_RECOVERY_REQUEST_NOT_FOUND";

    public AccountRecoveryNotFoundException(String requestId) {
        super("Account recovery request not found: " + requestId);
    }
}
