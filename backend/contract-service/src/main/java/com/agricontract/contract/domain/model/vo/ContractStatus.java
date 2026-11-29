package com.agricontract.contract.domain.model.vo;

public enum ContractStatus {
    OFFERED, NEGOTIATING, SIGNED, ACTIVE, SETTLED,
    /** D42: the parties cancelled a SIGNED contract whose deposit lock failed; escrow returns the locked deposits. */
    ACTIVATION_REFUND_PENDING,
    /** Terminal: every deposit returned to its owner, no penalty, no reputation effect. */
    ACTIVATION_FAILED,
    /** Terminal (#233, WITHDRAW_OFFER): a party ended the offer before the second signature. Nothing was locked. */
    WITHDRAWN,
    /**
     * Terminal (D105): ended by mutual termination or termination for breach, committed only once escrow cleared the
     * lock of its decision (D93).
     */
    TERMINATED,
    /** D128: the replacement draft reached SIGNED; this contract stops operating and its money goes back. */
    REPLACEMENT_PENDING,
    /** D128: the no-fault refund of every lock is issued; waits for escrow.contract_lock_cleared. */
    SUPERSEDE_REFUND_PENDING,
    /** Terminal (D128, MUTUAL_REPLACEMENT): every lock returned, supersededByContractId names the replacement. */
    SUPERSEDED
}
