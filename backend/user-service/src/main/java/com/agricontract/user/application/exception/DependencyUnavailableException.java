package com.agricontract.user.application.exception;

// 503: another service was needed and did not answer, or answered outside its contract. Nothing was recorded; safe to
// retry with the same key.
public class DependencyUnavailableException extends RuntimeException {
    public DependencyUnavailableException(String message) {
        super(message);
    }

    public DependencyUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
