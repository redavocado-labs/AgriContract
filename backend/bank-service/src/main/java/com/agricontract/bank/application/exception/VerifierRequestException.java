package com.agricontract.bank.application.exception;

public class VerifierRequestException extends RuntimeException {
    private final Code code;

    public VerifierRequestException(Code code) {
        super(code.message);
        this.code = code;
    }

    public Code code() {
        return code;
    }

    public enum Code {
        EXTERNAL_KEY_UNKNOWN("The verifier key is not registered"),
        EXTERNAL_SIGNATURE_INVALID("The signature or signed action is invalid"),
        SIGNATURE_TIMESTAMP_OUT_OF_WINDOW("The signed timestamp is outside the allowed window"),
        NONCE_REPLAYED("The verifier nonce has already been used"),
        SYSTEM_ALREADY_LOCKED("The system is already locked"),
        SYSTEM_NOT_LOCKED("The system is not locked"),
        PAYLOAD_TOO_LARGE("The request body exceeds 65536 bytes"),
        VALIDATION_ERROR("The request body must match ExternalVerifierRequest");

        private final String message;

        Code(String message) {
            this.message = message;
        }
    }
}
