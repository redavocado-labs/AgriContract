package com.agricontract.bank.application.port;

import com.agricontract.bank.application.dto.VerifierLockRequest.Action;

import java.time.Instant;
import java.util.UUID;

/** Lock the permanent row inside the caller's transaction before checking or changing state. */
public interface SystemLockStore {
    void lockExclusively();

    void lockForLedger();

    boolean isActive();

    boolean recordNonce(UUID nonce, Action action, Instant receivedAt);

    void activate(String reason, UUID nonce, Instant now);

    void release(UUID nonce, Instant now);
}
