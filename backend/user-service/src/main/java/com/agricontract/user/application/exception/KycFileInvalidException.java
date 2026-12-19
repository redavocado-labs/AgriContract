package com.agricontract.user.application.exception;

// 400: the upload request or the file itself was refused before anything was recorded.
public class KycFileInvalidException extends RuntimeException {
    public KycFileInvalidException(String message) {
        super(message);
    }
}
