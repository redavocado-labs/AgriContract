package com.agricontract.escrow.domain.model;

/** A deposit leg the bank has not answered for too long (D68). */
public record StuckLeg(String contractId, String legId) {
}
