package com.agricontract.contract.domain.model.milestone;

/** FundingCureView.status (#239, D117). */
public enum FundingCureStatus {
    /** The buyer has until the deadline to fund. */
    RUNNING,
    /** A bank or system failure stopped the clock; that time never counts against the buyer. */
    PAUSED,
    /** The window elapsed: SYSTEM attributed FUNDING_FAILURE to the buyer. */
    BREACH_DECIDED
}
