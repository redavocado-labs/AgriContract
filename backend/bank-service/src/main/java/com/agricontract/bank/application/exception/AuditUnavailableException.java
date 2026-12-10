package com.agricontract.bank.application.exception;

public class AuditUnavailableException extends RuntimeException {
    public AuditUnavailableException(String reason) {
        super(reason);
    }
}
