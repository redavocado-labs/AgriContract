package com.agricontract.inspection.application.exception;

public final class Level2OperationException extends RuntimeException {
    public enum Code {
        UNAUTHORIZED, FORBIDDEN, VALIDATION_ERROR, LEVEL2_ORG_EXISTS, IDEMPOTENCY_KEY_REUSED,
        LEVEL2_ORG_NOT_FOUND, LEVEL2_ORG_NOT_ALLOWED, LEVEL2_COMMISSION_NOT_FOUND, REPORT_NOT_FOUND,
        ASSIGNMENT_NOT_FOUND, ASSIGNMENT_STATE_CONFLICT
    }
    private final Code code;
    public Level2OperationException(Code code) { super(code.name()); this.code = code; }
    public Code code() { return code; }
}
