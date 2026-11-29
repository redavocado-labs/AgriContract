package com.agricontract.inspection.application.exception;

public final class Level2IntakeException extends RuntimeException {
    private final int status;
    private final String code;
    public Level2IntakeException(int status, String code) {
        super(code); this.status = status; this.code = code;
    }
    public int status() { return status; }
    public String code() { return code; }
}
