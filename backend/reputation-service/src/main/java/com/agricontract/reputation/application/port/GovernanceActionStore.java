package com.agricontract.reputation.application.port;

import java.time.Instant;
import java.util.UUID;

public interface GovernanceActionStore {
    record LockTarget(UUID entryId, UUID userId) {}
    record Action(UUID id, String type, LockTarget target, String reason, UUID proposer, String status) {}

    LockTarget activeLock(UUID entryId);
    void propose(Action action);
    Action acquire(UUID actionId);
    void appendOverride(Action action, UUID arbitrator);
    void decide(UUID actionId, String status, UUID arbitrator, Instant decidedAt);
    Instant now();
}
