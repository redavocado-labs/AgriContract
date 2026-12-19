package com.agricontract.rfq.application.exception;

/** 403 with a stable code (NOT_ORGANIZATION_MEMBER, TRADE_PERMISSION_REQUIRED, NOT_RFQ_OWNER, ...). */
public class RfqAccessDeniedException extends RuntimeException {
    private final String code;

    public RfqAccessDeniedException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String code() {
        return code;
    }
}
