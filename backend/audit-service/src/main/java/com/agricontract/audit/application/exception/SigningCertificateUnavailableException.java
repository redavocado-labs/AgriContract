package com.agricontract.audit.application.exception;

/**
 * 503 SIGNING_CERTIFICATE_UNAVAILABLE (D165): the chain has not recorded the configured PDF signing certificate yet, or
 * recorded another one (D154). The public page must not vouch for a key the chain does not hold.
 */
public class SigningCertificateUnavailableException extends RuntimeException {
    public SigningCertificateUnavailableException(String message) {
        super(message);
    }
}
