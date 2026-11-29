package com.agricontract.contract.domain.model.termination;

/**
 * The terminationType of contract.terminated that a contract reaches through a remedy decision (D105). WITHDRAW_OFFER
 * is not here: a withdrawn offer has no decision and no lock. MUTUAL_REPLACEMENT (D128) ends the old contract as
 * SUPERSEDED, not TERMINATED.
 */
public enum TerminationType {
    MUTUAL_TERMINATION,
    TERMINATION_FOR_BREACH,
    MUTUAL_REPLACEMENT
}
