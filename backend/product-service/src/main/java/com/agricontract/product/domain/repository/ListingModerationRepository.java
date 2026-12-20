package com.agricontract.product.domain.repository;

import com.agricontract.product.domain.model.vo.ListingId;
import com.agricontract.product.domain.model.vo.ListingModerationAction;

import java.time.Instant;
import java.util.Optional;

/** Append-only record of each suspend and unsuspend (D158), with the Idempotency-Key that made it. */
public interface ListingModerationRepository {

    record ModerationEvent(ListingId listingId, ListingModerationAction action, String actorId, String reason,
                           String idempotencyKey, Instant occurredAt) {
    }

    /** The change this OPERATOR made with this key, if any. */
    Optional<ModerationEvent> findByActorAndKey(String actorId, String idempotencyKey);

    /** Insert only; the same OPERATOR and key twice fails with WriteConflictException. */
    void record(ModerationEvent event);
}
