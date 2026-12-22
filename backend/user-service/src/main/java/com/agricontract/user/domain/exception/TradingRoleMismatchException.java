package com.agricontract.user.domain.exception;

// 403: the caller's realm role is not the organization's trading role (design §10.1).
public class TradingRoleMismatchException extends RuntimeException {
    public static final String CODE = "TRADING_ROLE_MISMATCH";

    public TradingRoleMismatchException(String message) {
        super(message);
    }
}
