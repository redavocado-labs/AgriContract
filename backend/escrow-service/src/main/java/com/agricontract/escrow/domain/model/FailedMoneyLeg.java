package com.agricontract.escrow.domain.model;

import java.math.BigDecimal;
import java.time.Instant;

/** A money command the bank refused; nextAttemptAt is null when no resend is left and an operator must act. */
public record FailedMoneyLeg(Kind kind, String contractId, String milestoneId, BigDecimal amount,
                             String failureReason, int failedAttempts, Instant nextAttemptAt) {

    public enum Kind {
        DEPOSIT_LOCK, REMEDY_LEG, SETTLEMENT_LEG
    }
}
