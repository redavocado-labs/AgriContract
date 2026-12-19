package com.agricontract.pdfsigning;

/** The platform signing key cannot be loaded; the service must not start without it (D154). */
public class DocumentSigningKeyException extends RuntimeException {

    public DocumentSigningKeyException(String message) {
        super(message);
    }

    public DocumentSigningKeyException(String message, Throwable cause) {
        super(message, cause);
    }
}
