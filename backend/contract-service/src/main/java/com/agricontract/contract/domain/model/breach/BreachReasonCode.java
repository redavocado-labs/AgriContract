package com.agricontract.contract.domain.model.breach;

/** The frozen breachReasonCode list (golden-flow-events.yaml, golden-flow-api.yaml BreachReasonCode). */
public enum BreachReasonCode {
    NON_DELIVERY,
    SHORTFALL,
    LATE_DELIVERY,
    QUALITY_BELOW_COMMITTED,
    SIDE_SELLING,
    PRODUCTION_SHOCK_NON_FM,
    FUNDING_FAILURE,
    LATE_PAYMENT,
    FAILURE_TO_RECEIVE,
    WRONGFUL_REJECTION,
    FORCE_MAJEURE,
    MUTUAL_EXIT,
    ACTIVATION_FAILURE;

    /**
     * D125 (#240): the reasons always decided on the milestone's record, with nothing to inspect. SHORTFALL is not one
     * of them: the BF-04 QUANTITY contest opens SHORTFALL cases that go to Level 1.5; only the SHORTFALL the system
     * opens at settlement is decided on the record (BreachCase#decidedOnRecord).
     */
    public boolean decidedWithoutInspection() {
        return switch (this) {
            case NON_DELIVERY, FAILURE_TO_RECEIVE, LATE_DELIVERY, SIDE_SELLING, WRONGFUL_REJECTION -> true;
            default -> false;
        };
    }

    /** D125 option C: a decision on these reasons attributes fault and reputation only, never money. */
    public boolean reputationOnly() {
        return this == LATE_DELIVERY || this == SIDE_SELLING || this == WRONGFUL_REJECTION;
    }
}
