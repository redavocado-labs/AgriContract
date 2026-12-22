package com.agricontract.user.domain.exception;

// setInspectorLicence on an account whose fixed role is not INSPECTOR (design §13): 409 NOT_AN_INSPECTOR.
public class NotAnInspectorException extends RuntimeException {
    public static final String CODE = "NOT_AN_INSPECTOR";

    public NotAnInspectorException(String userId) {
        super("Not an INSPECTOR account: " + userId);
    }
}
