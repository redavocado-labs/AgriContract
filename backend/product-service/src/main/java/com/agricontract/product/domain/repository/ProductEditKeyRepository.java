package com.agricontract.product.domain.repository;

import com.agricontract.product.domain.model.vo.ProductId;

import java.util.Optional;

/**
 * Idempotency-Keys of applied updateProduct requests, unique per seller account. Recorded in the same transaction as
 * the edit, so a key exists exactly when its edit committed.
 */
public interface ProductEditKeyRepository {

    record EditKey(ProductId productId, String requestFingerprint) {
    }

    Optional<EditKey> find(String sellerId, String idempotencyKey);

    /** A second record for the same seller and key fails with WriteConflictException. */
    void record(String sellerId, String idempotencyKey, EditKey editKey);
}
