package com.agricontract.user.application.port;

import java.util.Optional;
import java.util.UUID;

/**
 * Remembers which Idempotency-Key each actor already used for an operation, with a fingerprint of the request
 * (as contract-service). Must run inside the caller's transaction, so a failed command does not burn the key.
 */
public interface IdempotencyStore {

    enum Outcome {
        /** First time this key is seen: run the command. */
        FIRST,
        /** Same key, same request, already done: do nothing, return the current state. */
        REPLAY,
        /** Same key reused for another request: refuse. */
        CONFLICT
    }

    Outcome claim(String actorId, String operation, UUID idempotencyKey, String requestHash);

    /** REPLAY or CONFLICT when the key was already used, empty if not; claims nothing. */
    Optional<Outcome> lookup(String actorId, String operation, UUID idempotencyKey, String requestHash);

    /** After FIRST, same transaction: what the command created, for a replay to return. */
    void recordResult(String actorId, String operation, UUID idempotencyKey, String resultRef);

    /** After REPLAY: what the first run created, empty if it recorded nothing. */
    Optional<String> resultOf(String actorId, String operation, UUID idempotencyKey);
}
