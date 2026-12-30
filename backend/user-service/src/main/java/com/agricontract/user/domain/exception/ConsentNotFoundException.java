package com.agricontract.user.domain.exception;

import lombok.Getter;

// 404: no such consent statement, or no such RFQ, listing or contract.
@Getter
public class ConsentNotFoundException extends RuntimeException {
    private final String code;

    private ConsentNotFoundException(String code, String message) {
        super(message);
        this.code = code;
    }

    public static ConsentNotFoundException statement(String consentCode) {
        return new ConsentNotFoundException("CONSENT_STATEMENT_NOT_FOUND", "No consent statement: " + consentCode);
    }

    public static ConsentNotFoundException scope(String scopeId) {
        return new ConsentNotFoundException("CONSENT_SCOPE_NOT_FOUND", "Not found: " + scopeId);
    }
}
