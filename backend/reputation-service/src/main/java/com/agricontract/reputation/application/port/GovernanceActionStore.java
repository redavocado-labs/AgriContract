package com.agricontract.reputation.application.port;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface GovernanceActionStore {
    record LockTarget(UUID entryId, UUID userId) {}
    record PairTarget(UUID buyerId, UUID sellerId) {}
    record Action(UUID id, String type, LockTarget lock, PairTarget pair, String reason, UUID proposer,
                  Instant proposedAt, String status, UUID decidedBy, Instant decidedAt, String decisionNote) {}
    record Page<T>(List<T> content, int page, int size, long totalElements) {}
    record ActiveLock(UUID lockEntryId, UUID userId, String penalizedRole, Instant lockedAt,
                      Instant lockedUntil, UUID remedyDecisionId, UUID pendingActionId) {}

    record Decision(UUID actionId, String status, UUID actorId, String note) {}
    Decision decision(UUID commandId);
    void recordDecision(UUID commandId, Decision decision);

    LockTarget lock(UUID entryId);
    LockTarget activeLock(UUID entryId);
    void propose(Action action);
    Action acquire(UUID actionId);
    void lockProposer(UUID proposer);
    boolean claimStaffEvent(UUID eventId);
    List<Action> pendingByProposer(UUID proposer);
    void cancelDeadLetterProposals(UUID proposer);
    void cancel(UUID actionId, Instant decidedAt);
    void appendOverride(Action action, UUID arbitrator);
    void decide(UUID actionId, String status, UUID arbitrator, String note, Instant decidedAt);
    Page<Action> listActions(String status, UUID proposer, int page, int size);
    Page<ActiveLock> listActiveLocks(UUID userId, int page, int size);
    Instant now();
}
