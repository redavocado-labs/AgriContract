package com.agricontract.escrow.domain.model;

/** How a lock looks to a reader (golden-flow-api EscrowPositionStatus). CLOSED: nothing is locked any more. */
public enum EscrowPositionStatus {
    LOCK_PENDING,
    LOCKED,
    LOCK_FAILED,
    PAYOUT_PENDING,
    CLOSED
}
