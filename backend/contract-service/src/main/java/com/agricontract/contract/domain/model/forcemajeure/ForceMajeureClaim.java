package com.agricontract.contract.domain.model.forcemajeure;

import com.agricontract.calendar.VietnamBusinessDays;
import com.agricontract.contract.domain.model.milestone.MilestoneStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

/**
 * What a force majeure claim carries beside its BreachCase (D127, #244): the seller's statement and where the claim
 * stands. The BreachCase (reason FORCE_MAJEURE, same id) holds the evidence, the decision status and the contest window.
 *
 * @param claimNumber       1 for the first claim of the milestone, 2 for the one allowed after a rejection
 * @param reportDeadline    eventKnownOn + forceMajeureReportWindowDays Vietnam business days (expires end of day ICT)
 * @param late              filed after reportDeadline; lateReason is then required and the ARBITRATOR weighs it
 * @param previousStatus    the milestone state before the claim, restored when it is rejected or partly approved
 * @param heldBreachCaseId  the NON_DELIVERY or FAILURE_TO_RECEIVE case whose decision the claim holds, else null
 * @param decision          the ARBITRATOR's latest decision, null until there is one
 * @param finalAt           when the decision became final (window passed or decided again after a contest)
 * @param appliedAt         when the final decision took effect on the milestone; later than finalAt only while a
 *                          funding lock was in flight
 */
public record ForceMajeureClaim(String forceMajeureClaimId, String contractId, String milestoneId, int milestoneIndex,
                                int claimNumber, LocalDate eventKnownOn, LocalDate reportDeadline, boolean late,
                                String lateReason, BigDecimal remainingQuantityKg, BigDecimal committedQuantity,
                                MilestoneStatus previousStatus, String heldBreachCaseId, Instant claimedAt,
                                ForceMajeureDecision decision, Instant finalAt, Instant appliedAt) {
    public static final int MAX_CLAIMS_PER_MILESTONE = 2;
    public static final int MAX_LATE_REASON = 1000;

    public ForceMajeureClaim {
        Objects.requireNonNull(forceMajeureClaimId, "forceMajeureClaimId");
        Objects.requireNonNull(contractId, "contractId");
        Objects.requireNonNull(milestoneId, "milestoneId");
        Objects.requireNonNull(eventKnownOn, "eventKnownOn");
        Objects.requireNonNull(reportDeadline, "reportDeadline");
        Objects.requireNonNull(remainingQuantityKg, "remainingQuantityKg");
        Objects.requireNonNull(committedQuantity, "committedQuantity");
        Objects.requireNonNull(previousStatus, "previousStatus");
        Objects.requireNonNull(claimedAt, "claimedAt");
        if (claimNumber < 1 || claimNumber > MAX_CLAIMS_PER_MILESTONE) {
            throw new IllegalArgumentException("claimNumber must be 1 or 2");
        }
        if (finalAt != null && decision == null) {
            throw new IllegalArgumentException("a final claim has a decision");
        }
        if (appliedAt != null && finalAt == null) {
            throw new IllegalArgumentException("only a final decision is applied");
        }
    }

    /**
     * A new claim. 400 (IllegalArgumentException) for a future eventKnownOn, a remainingQuantityKg outside
     * 0..committedQuantity or with more than three decimals, and a late claim without lateReason. Inside the window
     * lateReason is ignored.
     *
     * @param reportWindowDays forceMajeureReportWindowDays of the signed terms
     */
    public static ForceMajeureClaim file(String claimId, String contractId, String milestoneId, int milestoneIndex,
                                         int claimNumber, LocalDate eventKnownOn, BigDecimal remainingQuantityKg,
                                         String lateReason, BigDecimal committedQuantity, MilestoneStatus previous,
                                         String heldBreachCaseId, int reportWindowDays, Instant now,
                                         VietnamBusinessDays calendar) {
        Objects.requireNonNull(eventKnownOn, "eventKnownOn");
        Objects.requireNonNull(remainingQuantityKg, "remainingQuantityKg");
        LocalDate today = now.atZone(VietnamBusinessDays.ICT).toLocalDate();
        if (eventKnownOn.isAfter(today)) {
            throw new IllegalArgumentException("eventKnownOn must not be in the future");
        }
        if (remainingQuantityKg.signum() < 0 || remainingQuantityKg.compareTo(committedQuantity) > 0) {
            throw new IllegalArgumentException("remainingQuantityKg must be between 0 and the committed quantity "
                    + committedQuantity.stripTrailingZeros().toPlainString() + " kg");
        }
        if (remainingQuantityKg.stripTrailingZeros().scale() > 3) {
            throw new IllegalArgumentException("remainingQuantityKg takes at most three decimals");
        }
        LocalDate deadline = reportDeadline(eventKnownOn, reportWindowDays, calendar);
        boolean late = today.isAfter(deadline);
        String reason = null;
        if (late) {
            if (lateReason == null || lateReason.isBlank()) {
                throw new IllegalArgumentException("The report window closed on " + deadline
                        + "; lateReason is required for a late claim");
            }
            if (lateReason.length() > MAX_LATE_REASON) {
                throw new IllegalArgumentException("lateReason holds at most " + MAX_LATE_REASON + " characters");
            }
            reason = lateReason.strip();
        }
        return new ForceMajeureClaim(claimId, contractId, milestoneId, milestoneIndex, claimNumber, eventKnownOn,
                deadline, late, reason, remainingQuantityKg.stripTrailingZeros(), committedQuantity.stripTrailingZeros(),
                previous, heldBreachCaseId, now, null, null, null);
    }

    /** eventKnownOn plus {@code days} Vietnam business days. */
    public static LocalDate reportDeadline(LocalDate eventKnownOn, int days, VietnamBusinessDays calendar) {
        if (days < 1) {
            throw new IllegalArgumentException("forceMajeureReportWindowDays must be at least 1");
        }
        LocalDate date = eventKnownOn;
        int remaining = days;
        while (remaining > 0) {
            date = date.plusDays(1);
            if (calendar.isBusinessDay(date)) {
                remaining--;
            }
        }
        return date;
    }

    /**
     * D127: how many more claims the seller may file on the milestone, given its claims oldest first: 2 with none, 1
     * after a final rejection of the first, 0 while one is under review, after an approval or after a second claim.
     */
    public static int claimsLeft(List<ForceMajeureClaim> claims) {
        if (claims.isEmpty()) {
            return MAX_CLAIMS_PER_MILESTONE;
        }
        ForceMajeureClaim latest = claims.get(claims.size() - 1);
        boolean rejected = latest.finalAt() != null && latest.decision() == ForceMajeureDecision.REJECTED;
        return rejected ? MAX_CLAIMS_PER_MILESTONE - claims.size() : 0;
    }

    /** Nothing left to deliver: an approval ends the milestone. */
    public boolean totalLoss() {
        return remainingQuantityKg.signum() == 0;
    }

    public boolean decisionFinal() {
        return finalAt != null;
    }

    /** The ARBITRATOR decided (again). Not final yet unless {@link #finalized} follows. */
    public ForceMajeureClaim decided(ForceMajeureDecision value) {
        Objects.requireNonNull(value, "decision");
        if (finalAt != null) {
            throw new IllegalStateException("Claim " + forceMajeureClaimId + " is already final");
        }
        return new ForceMajeureClaim(forceMajeureClaimId, contractId, milestoneId, milestoneIndex, claimNumber,
                eventKnownOn, reportDeadline, late, lateReason, remainingQuantityKg, committedQuantity,
                previousStatus, heldBreachCaseId, claimedAt, value, null, null);
    }

    /** The decision is final: the contest window passed, or another ARBITRATOR decided the contest. */
    public ForceMajeureClaim finalized(Instant at) {
        Objects.requireNonNull(at, "at");
        if (decision == null) {
            throw new IllegalStateException("Claim " + forceMajeureClaimId + " has no decision to make final");
        }
        if (finalAt != null) {
            return this;
        }
        return new ForceMajeureClaim(forceMajeureClaimId, contractId, milestoneId, milestoneIndex, claimNumber,
                eventKnownOn, reportDeadline, late, lateReason, remainingQuantityKg, committedQuantity,
                previousStatus, heldBreachCaseId, claimedAt, decision, at, null);
    }

    /** The final decision took effect on the milestone. */
    public ForceMajeureClaim applied(Instant at) {
        Objects.requireNonNull(at, "at");
        if (finalAt == null) {
            throw new IllegalStateException("Claim " + forceMajeureClaimId + " is not final");
        }
        return new ForceMajeureClaim(forceMajeureClaimId, contractId, milestoneId, milestoneIndex, claimNumber,
                eventKnownOn, reportDeadline, late, lateReason, remainingQuantityKg, committedQuantity,
                previousStatus, heldBreachCaseId, claimedAt, decision, finalAt, at);
    }
}
