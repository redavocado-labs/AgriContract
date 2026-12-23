package com.agricontract.escrow.application.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * A participant's money over all their contracts.
 *
 * @param locked            still held by the bank out of what they locked
 * @param releasedThisMonth their locked money that went to the other party this month
 * @param receivedThisMonth everything paid to them this month, their own money coming back included
 * @param nextPayouts       milestones they are still to be paid for, longest locked first
 */
public record EscrowSummary(BigDecimal locked, BigDecimal releasedThisMonth, BigDecimal receivedThisMonth,
                            List<NextPayout> nextPayouts) {

    public record NextPayout(String contractId, String milestoneId, BigDecimal amount) {
    }
}
