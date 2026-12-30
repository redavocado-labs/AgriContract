package com.agricontract.product.domain.model.vo;

// RESERVED -> SIGNED_RELEASABLE -> COMMITTED -> TERMINATED; RESERVED | SIGNED_RELEASABLE -> RELEASED
public enum ReservationStatus {
    RESERVED,
    SIGNED_RELEASABLE,
    COMMITTED,
    RELEASED,
    /** The contract ended after activation; the undelivered quantity went back to the listing (#820). */
    TERMINATED;

    public boolean canTransitionTo(ReservationStatus target) {
        return switch (this) {
            case RESERVED -> target == SIGNED_RELEASABLE || target == RELEASED;
            case SIGNED_RELEASABLE -> target == COMMITTED || target == RELEASED;
            case COMMITTED -> target == TERMINATED;
            case RELEASED, TERMINATED -> false;
        };
    }
}
