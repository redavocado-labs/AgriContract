package com.agricontract.escrow.domain.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * One lock of a contract, a deposit or the batch of a milestone, with everything paid or being paid out of it. Read
 * only. All amounts shown to a reader come from here, so what was locked always equals what is still locked plus what
 * went to the other party plus what went back to the owner.
 *
 * @param ownerId           who locked the money
 * @param milestoneId       null for a deposit
 * @param milestoneIndex    null for a deposit
 * @param lockFailureReason the last refusal of the lock, null when there was none
 */
public record EscrowPosition(String contractId, FundType fundType, String milestoneId, Integer milestoneIndex,
                             String ownerId, BigDecimal amount, LockState lock, Instant lockedAt,
                             String lockFailureReason, List<Payout> payouts) {

    public enum FundType {
        BUYER_DEPOSIT, SELLER_DEPOSIT, MILESTONE_PAYMENT
    }

    /** PENDING includes a refused lock that is resent by itself; NEVER: cancelled before anything was locked. */
    public enum LockState {
        PENDING, FAILED, HELD, NEVER
    }

    /** A bank command that moves money out of the lock; completedAt is null until the bank confirmed it. */
    public record Payout(String payeeId, BigDecimal amount, Instant completedAt, String failureReason) {
        public boolean completed() {
            return completedAt != null;
        }
    }

    public EscrowPosition {
        payouts = List.copyOf(payouts);
    }

    /** What the bank still holds of this lock. */
    public BigDecimal locked() {
        return lock == LockState.HELD ? amount.subtract(sum(payouts.stream().filter(Payout::completed).toList()))
                : BigDecimal.ZERO;
    }

    /** Paid to the other party. */
    public BigDecimal released() {
        return sum(payouts.stream().filter(p -> p.completed() && !ownerId.equals(p.payeeId())).toList());
    }

    /** Given back to who locked it. */
    public BigDecimal refunded() {
        return sum(payouts.stream().filter(p -> p.completed() && ownerId.equals(p.payeeId())).toList());
    }

    public EscrowPositionStatus status() {
        return switch (lock) {
            case PENDING -> EscrowPositionStatus.LOCK_PENDING;
            case FAILED -> EscrowPositionStatus.LOCK_FAILED;
            case NEVER -> EscrowPositionStatus.CLOSED;
            case HELD -> locked().signum() == 0 ? EscrowPositionStatus.CLOSED
                    : payouts.stream().allMatch(Payout::completed) ? EscrowPositionStatus.LOCKED
                    : EscrowPositionStatus.PAYOUT_PENDING;
        };
    }

    /** When the last of the money left; null while some is still locked or none ever was. */
    public Instant closedAt() {
        return lock == LockState.HELD && locked().signum() == 0
                ? payouts.stream().map(Payout::completedAt).filter(Objects::nonNull).max(Comparator.naturalOrder())
                        .orElse(null)
                : null;
    }

    /** Why the money does not move: the refused lock, or else a refused payout. */
    public String failureReason() {
        return switch (lock) {
            case PENDING, FAILED -> lockFailureReason;
            case NEVER -> null;
            case HELD -> payouts.stream().filter(p -> !p.completed()).map(Payout::failureReason)
                    .filter(Objects::nonNull).findFirst().orElse(null);
        };
    }

    private static BigDecimal sum(List<Payout> some) {
        return some.stream().map(Payout::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
