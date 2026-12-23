package com.agricontract.bank.application.port;

import com.agricontract.bank.application.dto.SystemLockAction;
import com.agricontract.bank.application.dto.VerifierLockRequest.Action;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Lock the permanent row inside the caller's transaction before checking or changing state. */
public interface SystemLockStore {
    void lockExclusively();

    void lockForLedger();

    boolean isActive();

    boolean recordNonce(UUID nonce, Action action, Instant receivedAt);

    void activate(String reason, String verifierOrgId, UUID nonce, Instant now);

    void release(String reason, String verifierOrgId, UUID nonce, Instant now);

    /** Lock and unlock actions, newest first. The newest one is the current state. */
    List<SystemLockAction> history(int limit);
}
