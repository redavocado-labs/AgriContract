package com.agricontract.rfq.application.port;

import java.util.Optional;
import java.util.UUID;

/**
 * Idempotency-Key per actor and operation, with a hash of the request. Runs in the command's transaction, so a
 * failed command does not burn the key.
 */
public interface IdempotencyStore {

    enum Outcome { FIRST, REPLAY, CONFLICT }

    Outcome claim(UUID actorId, String operation, UUID key, String requestHash);

    void recordResult(UUID actorId, String operation, UUID key, String resultRef);

    Optional<String> resultOf(UUID actorId, String operation, UUID key);
}
