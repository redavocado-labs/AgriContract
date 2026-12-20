package com.agricontract.user.application.exception;

// The Idempotency-Key was already used by this actor for another request: 409 IDEMPOTENCY_KEY_REUSED.
public class IdempotencyKeyReusedException extends RuntimeException {
    public IdempotencyKeyReusedException() {
        super("This Idempotency-Key was already used for another request");
    }
}
