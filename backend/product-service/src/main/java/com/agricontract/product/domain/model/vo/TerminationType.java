package com.agricontract.product.domain.model.vo;

/** terminationType of contract.terminated (contracts/events/golden-flow-events.yaml). */
public enum TerminationType {
    WITHDRAW_OFFER,
    MUTUAL_TERMINATION,
    MUTUAL_REPLACEMENT,
    TERMINATION_FOR_BREACH,
    /** Not published today (D127); the same rule applies if it ever is. */
    TERMINATION_FOR_FORCE_MAJEURE,
    ACTIVATION_FAILURE;

    /** False for the two types whose reservation contract.withdrawn / contract.activation_failed already released. */
    public boolean endsCommittedReservation() {
        return this != WITHDRAW_OFFER && this != ACTIVATION_FAILURE;
    }
}
