package com.agricontract.user.application.exception;

// 503: file-service did not answer, or answered 5xx or outside its contract. Safe to retry with the same key.
public class FileServiceUnavailableException extends RuntimeException {
    public FileServiceUnavailableException(String message) {
        super(message);
    }

    public FileServiceUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
