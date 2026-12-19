package com.agricontract.user.domain.repository;

import java.time.Instant;

// Each resubmitMyKyc that sent a REJECTED profile back to PENDING, by its Idempotency-Key: a repeat of the same key
// is answered 204 again instead of 409.
public interface KycResubmissionRepository {

    boolean exists(String userId, String idempotencyKey);

    // Caller's transaction.
    void insert(String userId, String idempotencyKey, Instant resubmittedAt);
}
