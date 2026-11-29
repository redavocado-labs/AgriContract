package com.agricontract.product.domain.repository;

import com.agricontract.product.domain.model.vo.PlotWriteOperation;
import com.agricontract.product.domain.model.vo.RegistryEntryId;

import java.time.Instant;
import java.util.Optional;

/**
 * Idempotency-Keys of registerPlot and updatePlot (D113): one key space per seller across both operations, holding
 * the first successful answer exactly as it was sent.
 */
public interface PlotWriteKeyRepository {

    /**
     * @param target             the plot of an updatePlot; null for registerPlot
     * @param requestFingerprint SHA-256 hex of the operation, the target and the request body
     * @param responseBody       the answer's JSON body
     */
    record StoredWrite(PlotWriteOperation operation, RegistryEntryId target, String requestFingerprint,
                       int responseStatus, String responseBody) {
    }

    Optional<StoredWrite> find(String sellerId, String idempotencyKey);

    /**
     * Stores the key in the caller's transaction, with the plot writes it answers. A concurrent second use of the
     * key is WriteConflictException.
     */
    void record(String sellerId, String idempotencyKey, StoredWrite write, Instant now);
}
