package com.agricontract.reputation.application.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Application results independent of persistence models. */
public final class GovernanceViews {
    private GovernanceViews() {}
    public record Action(UUID id, String type, UUID lockEntryId, UUID targetUserId, UUID buyerId,
                         UUID sellerId, String reason, UUID proposer, Instant proposedAt, String status,
                         UUID decidedBy, Instant decidedAt, String decisionNote) {}
    public record ActiveLock(UUID lockEntryId, UUID userId, String penalizedRole, Instant lockedAt,
                             Instant lockedUntil, UUID remedyDecisionId, UUID pendingActionId) {}
    public record Pair(UUID buyerId, UUID sellerId, Instant firstDetectedAt, Instant lastDetectedAt,
                       Instant reviewDueAt, int contractCount, UUID pendingActionId) {}
    public record Page<T>(List<T> content, int page, int size, long totalElements) {}
}
