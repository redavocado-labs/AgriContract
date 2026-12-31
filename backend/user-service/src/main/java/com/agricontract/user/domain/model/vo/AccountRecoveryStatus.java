package com.agricontract.user.domain.model.vo;

/**
 * SUBMITTED -> WAITING (approved, 2 business days) -> COMPLETED; WAITING -> OBJECTED ("Not me") -> COMPLETED or REJECTED;
 * SUBMITTED -> REJECTED (design §14).
 */
public enum AccountRecoveryStatus {
    SUBMITTED,
    WAITING,
    OBJECTED,
    COMPLETED,
    REJECTED
}
