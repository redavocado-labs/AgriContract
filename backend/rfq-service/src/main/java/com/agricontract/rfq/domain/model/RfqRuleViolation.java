package com.agricontract.rfq.domain.model;

/** A request the RFQ rules refuse. {@code code} is the machine-readable error code; the message quotes no input. */
public class RfqRuleViolation extends RuntimeException {

    public enum Kind { INVALID, CONFLICT }

    private final Kind kind;
    private final String code;

    public RfqRuleViolation(Kind kind, String code, String message) {
        super(message);
        this.kind = kind;
        this.code = code;
    }

    public static RfqRuleViolation invalid(String code, String message) {
        return new RfqRuleViolation(Kind.INVALID, code, message);
    }

    public static RfqRuleViolation conflict(String code, String message) {
        return new RfqRuleViolation(Kind.CONFLICT, code, message);
    }

    public Kind kind() {
        return kind;
    }

    public String code() {
        return code;
    }
}
