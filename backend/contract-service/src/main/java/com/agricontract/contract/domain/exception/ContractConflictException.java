package com.agricontract.contract.domain.exception;

/** A command that is valid in itself but not allowed in the contract's current state (HTTP 409). */
public class ContractConflictException extends RuntimeException {
    public static final String TERMS_FROZEN = "CONTRACT_TERMS_FROZEN";
    public static final String NOT_NEGOTIABLE = "CONTRACT_NOT_NEGOTIABLE";
    public static final String LEGACY_TERMS = "CONTRACT_HAS_NO_COFFEE_TERMS";
    public static final String NOT_SIGNABLE = "CONTRACT_NOT_SIGNABLE";
    public static final String ALREADY_SIGNED = "CONTRACT_ALREADY_SIGNED_BY_ACTOR";
    public static final String CONSENT_STATEMENT_OUTDATED = "CONSENT_STATEMENT_OUTDATED";
    public static final String PRESENTED_CONTENT_STALE = "PRESENTED_CONTENT_HASH_MISMATCH";
    public static final String TERMS_CHANGED_SINCE_CODE = "OTP_TERMS_CHANGED";
    public static final String COUNTERPARTY_NOT_ELIGIBLE = "COUNTERPARTY_NOT_ELIGIBLE";
    public static final String NOT_ACTIVATABLE = "CONTRACT_NOT_ACTIVATABLE";
    /** RetryDepositLock on a contract whose deposit lock has not failed (no escrow.deposit_lock_failed, D42). */
    public static final String ACTIVATION_NOT_FAILED = "ACTIVATION_NOT_FAILED";
    /** D42: cancel request outside SIGNED-with-a-failed-lock, or after the refund started. */
    public static final String NOT_CANCELLABLE = "CONTRACT_NOT_CANCELLABLE";
    /** D42: this party already has a standing cancel request. */
    public static final String CANCEL_ALREADY_REQUESTED = "CANCEL_ALREADY_REQUESTED";
    /** D42: withdraw without a standing request of the caller. */
    public static final String NO_CANCEL_REQUEST = "NO_CANCEL_REQUEST";
    /** #233: withdraw after the second signature (SIGNED or later) or on an already ended offer. */
    public static final String NOT_WITHDRAWABLE = "CONTRACT_NOT_WITHDRAWABLE";
    /** F18 (#232): the second signature on terms whose total differs from the stored reserved quantity. */
    public static final String RESERVED_QUANTITY_MISMATCH = "RESERVED_QUANTITY_MISMATCH";
    /** D67: the second signature when a milestone's funding date (delivery date minus the lead) is already past. */
    public static final String DELIVERY_SCHEDULE_TOO_SOON = "DELIVERY_SCHEDULE_TOO_SOON";

    /** D71-D75: the contract is not ACTIVE, or the milestone is not at the step this action needs. */
    public static final String MILESTONE_ACTION_NOT_ALLOWED = "MILESTONE_ACTION_NOT_ALLOWED";
    /** D75: the seller's correction window has passed, or the buyer has recorded receipt. */
    public static final String WEIGH_CORRECTION_CLOSED = "WEIGH_CORRECTION_CLOSED";
    /** D71: a named file is still being scanned. */
    public static final String EVIDENCE_NOT_READY = "EVIDENCE_NOT_READY";
    /** D71: a named file failed the scan. */
    public static final String EVIDENCE_REJECTED = "EVIDENCE_REJECTED";
    /** D74: the presentedContentHash of an operational consent is not the server's hash of the action content. */
    public static final String CONSENT_CONTENT_MISMATCH = "CONSENT_CONTENT_MISMATCH";
    /** D77: the contract requires an inspection report before settlement and none is confirmed yet. */
    public static final String INSPECTION_REPORT_PENDING = "INSPECTION_REPORT_PENDING";

    /** D80: the breach case is not at the step this action needs (review from REPORTED, resolve from UNDER_REVIEW). */
    public static final String BREACH_CASE_ACTION_NOT_ALLOWED = "BREACH_CASE_ACTION_NOT_ALLOWED";
    /** D81: the decision differs from the case's computedResolution, or INSPECTOR_L1_5 has none to approve. */
    /** D125: NON_DELIVERY before the delivery deadline, FAILURE_TO_RECEIVE before the receive window closes. */
    public static final String BREACH_REPORT_TOO_EARLY = "BREACH_REPORT_TOO_EARLY";
    /** D125: a contested #240 case is decided again by an ARBITRATOR other than the one who decided it. */
    public static final String SAME_ARBITRATOR = "SAME_ARBITRATOR";
    /** D125: NON_DELIVERY while a force majeure claim on the milestone is under review. */
    public static final String FORCE_MAJEURE_PENDING = "FORCE_MAJEURE_PENDING";
    /** D127: a milestone takes at most two force majeure claims, the second only after a rejection. */
    public static final String FORCE_MAJEURE_CLAIM_LIMIT = "FORCE_MAJEURE_CLAIM_LIMIT";
    public static final String RESOLUTION_MISMATCH = "RESOLUTION_MISMATCH";

    /** D57, D92: the milestone is not at a moment where a concession or a settlement can end its dispute. */
    public static final String DISPUTE_EXIT_NOT_ALLOWED = "DISPUTE_EXIT_NOT_ALLOWED";
    /**
     * D57, D92: a second proposal, the proposer accepting its own, an acceptance with another amount, or no open
     * proposal to withdraw or refuse.
     */
    public static final String SETTLEMENT_PROPOSAL_CONFLICT = "SETTLEMENT_PROPOSAL_CONFLICT";

    /** D93: OPERATOR RetryRemedyLegs on a contract that is not ACTIVE. */
    public static final String REMEDY_RETRY_NOT_ALLOWED = "REMEDY_RETRY_NOT_ALLOWED";

    /** D105: termination on a contract that is not ACTIVE. */
    public static final String NOT_TERMINABLE = "CONTRACT_NOT_TERMINABLE";
    /** D105: the contract already waits for the money of its terminal decision; everything but reading is frozen. */
    public static final String TERMINATING = "CONTRACT_TERMINATING";
    /** D105: a milestone is weighed but not SETTLED, or its funding lock is in flight. */
    public static final String DELIVERY_IN_PROGRESS = "MILESTONE_DELIVERY_IN_PROGRESS";
    /** D105: the other party has an open proposal, the proposer confirms its own, or there is none open to confirm. */
    public static final String MUTUAL_PROPOSAL_CONFLICT = "MUTUAL_TERMINATION_PROPOSAL_CONFLICT";
    /** D105: the party already made its 3 mutual termination proposals on this contract. */
    public static final String MUTUAL_PROPOSAL_LIMIT = "MUTUAL_TERMINATION_PROPOSAL_LIMIT";
    /** D105: the 3 business day right to terminate on that decision has passed. */
    public static final String TERMINATION_RIGHT_EXPIRED = "TERMINATION_RIGHT_EXPIRED";
    /** D105: the caller has an open fault of its own. */
    public static final String TERMINATION_RIGHT_BLOCKED = "TERMINATION_RIGHT_BLOCKED";
    /** D105: the decision named is not a FINALIZED fault decision of this contract. */
    public static final String TERMINATION_BASIS_INVALID = "TERMINATION_BASIS_INVALID";

    /** D186: the counterparty's contact is shown only while the contract is ACTIVE. */
    public static final String NOT_ACTIVE = "CONTRACT_NOT_ACTIVE";

    private final String code;

    public ContractConflictException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}
