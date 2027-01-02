package com.agricontract.user.application.exception;

// 503: notification-service or its SMS provider did not accept the code. Nothing to undo: the code was expired.
public class VerificationSmsNotSentException extends RuntimeException {
    public VerificationSmsNotSentException(String message, Throwable cause) {
        super(message, cause);
    }
}
