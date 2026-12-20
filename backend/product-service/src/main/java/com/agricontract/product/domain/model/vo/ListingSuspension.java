package com.agricontract.product.domain.model.vo;

import java.time.Instant;

/**
 * An OPERATOR's suspension of a listing (D158): a flag beside the status, which it never changes. Null on the listing
 * while it is not suspended.
 */
public record ListingSuspension(Instant suspendedAt, String reason, String suspendedBy) {

    public static final int MAX_REASON_LENGTH = 500;

    public ListingSuspension {
        if (suspendedAt == null) throw new IllegalArgumentException("suspendedAt must not be null");
        if (reason == null || reason.isBlank()) throw new IllegalArgumentException("reason must not be blank");
        if (reason.length() > MAX_REASON_LENGTH) {
            throw new IllegalArgumentException("reason must be at most " + MAX_REASON_LENGTH + " characters");
        }
        if (suspendedBy == null || suspendedBy.isBlank()) {
            throw new IllegalArgumentException("suspendedBy must not be blank");
        }
    }
}
