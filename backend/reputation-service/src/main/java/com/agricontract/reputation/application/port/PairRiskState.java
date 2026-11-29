package com.agricontract.reputation.application.port;

import java.time.Instant;
import java.util.UUID;

/** Governance boundary over the authoritative pair projection owned by #270. */
public interface PairRiskState {
    record Pair(UUID buyerId, UUID sellerId, Instant firstDetectedAt, Instant lastDetectedAt,
                Instant reviewDueAt, int contractCount, UUID pendingActionId) {}
    Pair requireElevated(UUID buyerId, UUID sellerId);
    /** Must join the caller's writable transaction and fail unless the pair is still ELEVATED_RISK. */
    void clear(UUID buyerId, UUID sellerId);
    GovernanceActionStore.Page<Pair> listElevated(int page, int size);
}
