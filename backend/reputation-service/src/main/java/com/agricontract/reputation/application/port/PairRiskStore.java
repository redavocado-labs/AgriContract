package com.agricontract.reputation.application.port;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PairRiskStore {
    record PairId(UUID buyerId, UUID sellerId) {}
    record Detection(UUID eventId, PairId pair, Instant detectedAt, int contractCount) {}
    record ElevatedPair(PairId pair, Instant firstDetectedAt, Instant lastDetectedAt,
                        Instant reviewDueAt, int contractCount) {}
    record DuePair(PairId pair, Instant reviewDueAt) {}
    record Page(List<ElevatedPair> content, long totalElements) {}

    boolean claim(Detection detection);
    void elevate(Detection detection, Instant reviewDueAt);
    List<DuePair> findDue(Instant cutoff, DuePair after, int limit);
    boolean clearExpired(PairId pair, Instant cutoff);

    /** Used by governance proposals inside their transaction to serialize with clearance. */
    Optional<ElevatedPair> findElevatedForUpdate(PairId pair);

    /** Joins governance approval's write transaction. False means the pair is no longer elevated. */
    boolean clearByGovernance(PairId pair);

    Page listElevated(int page, int size);
}
