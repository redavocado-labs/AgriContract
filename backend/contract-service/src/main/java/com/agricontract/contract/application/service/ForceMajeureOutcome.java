package com.agricontract.contract.application.service;

import com.agricontract.calendar.VietnamBusinessDays;
import com.agricontract.contract.application.port.ContractEventPublisher;
import com.agricontract.contract.application.port.MilestoneStatusMail;
import com.agricontract.contract.application.port.TransactionRunner;
import com.agricontract.contract.domain.model.Contract;
import com.agricontract.contract.domain.model.breach.BreachCase;
import com.agricontract.contract.domain.model.breach.DecisionSource;
import com.agricontract.contract.domain.model.consent.SignerRole;
import com.agricontract.contract.domain.model.forcemajeure.ForceMajeureClaim;
import com.agricontract.contract.domain.model.forcemajeure.ForceMajeureDecision;
import com.agricontract.contract.domain.model.milestone.FundingStatus;
import com.agricontract.contract.domain.model.milestone.Milestone;
import com.agricontract.contract.domain.model.milestone.MilestoneSettlement;
import com.agricontract.contract.domain.model.milestone.MilestoneStatus;
import com.agricontract.contract.domain.model.remedy.RemedyDecision;
import com.agricontract.contract.domain.model.remedy.RemedyFundType;
import com.agricontract.contract.domain.model.remedy.RemedyLeg;
import com.agricontract.contract.domain.model.remedy.RemedyStatus;
import com.agricontract.contract.domain.model.remedy.RemedyType;
import com.agricontract.contract.domain.model.terms.VndAmount;
import com.agricontract.contract.domain.repository.BreachCaseRepository;
import com.agricontract.contract.domain.repository.ForceMajeureClaimRepository;
import com.agricontract.contract.domain.repository.MilestoneRepository;
import com.agricontract.contract.domain.repository.RemedyDecisionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * D127 (#244): what a final force majeure decision does. A decision is final when its contest window passed or when
 * another ARBITRATOR decided the contest; milestone.force_majeure_resolved is written then, once per claim. It then
 * takes effect on the milestone:
 * <ul>
 *   <li>APPROVED, nothing left to deliver: the milestone is SETTLED with nothing for the seller; a locked batch goes
 *       back to the buyer through a no-fault RemedyDecision (remedy.finalized, PAYMENT_REFUND leg); no penalty, no
 *       reputation effect. A lock still in flight defers this until escrow answers ({@link #apply} is retried).</li>
 *   <li>APPROVED with some left: the milestone goes back to the state it had, owing the remaining quantity.</li>
 *   <li>REJECTED: the milestone goes back to the state it had.</li>
 * </ul>
 * Either way the review time is added to the delivery deadline (D123 rounding). A #240 decision the claim held is
 * cancelled on an approval and runs on after a rejection, its contest window open again for 2 business days. Runs in
 * the caller's transaction, under the contract lock and the claim's BreachCase lock.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ForceMajeureOutcome {
    private final ForceMajeureClaimRepository claims;
    private final BreachCaseRepository breachCases;
    private final MilestoneRepository milestones;
    private final RemedyDecisionRepository remedyDecisions;
    private final ContractEventPublisher events;
    private final ContractCompletion completion;
    private final VietnamBusinessDays calendar;
    private final TransactionRunner transactions;

    /** The decision on {@code claimCase} is final at {@code now}; it takes effect at once when it can. */
    public void makeFinal(Contract contract, BreachCase claimCase, ForceMajeureClaim claim, Instant now) {
        transactions.requireTransaction();
        ForceMajeureClaim finalClaim = claim.finalized(now);
        claims.update(finalClaim);
        events.forceMajeureResolved(finalClaim, now);
        log.info("event=force_majeure_final contractId={} milestoneId={} forceMajeureClaimId={} decision={}",
                claim.contractId(), claim.milestoneId(), claim.forceMajeureClaimId(), finalClaim.decision());
        apply(contract, claimCase, finalClaim, now);
    }

    /**
     * Applies a final decision to the milestone. Returns false, changing nothing, while a total loss waits for a
     * funding lock in flight; true once applied (or when it already was).
     */
    public boolean apply(Contract contract, BreachCase claimCase, ForceMajeureClaim claim, Instant now) {
        transactions.requireTransaction();
        if (claim.appliedAt() != null) {
            return true;
        }
        if (!claim.decisionFinal()) {
            throw new IllegalStateException("Claim " + claim.forceMajeureClaimId() + " is not final");
        }
        Milestone milestone = milestones.findByIdForUpdate(claim.milestoneId()).orElseThrow(
                () -> new IllegalStateException("Milestone " + claim.milestoneId() + " not found"));
        boolean approved = claim.decision() == ForceMajeureDecision.APPROVED;
        if (approved && claim.totalLoss() && milestone.fundingStatus() == FundingStatus.FUNDING_PENDING) {
            log.info("event=force_majeure_apply_deferred reason=funding_in_flight forceMajeureClaimId={}",
                    claim.forceMajeureClaimId());
            return false;
        }
        int paused = Milestone.businessDaysTouched(claim.claimedAt(), now, calendar);
        String arbitrator = claimCase.resolvedByActorId();
        if (approved && claim.totalLoss()) {
            MilestoneSettlement settlement = milestone.settleByForceMajeure(now);
            milestones.update(milestone);
            supersedeHeld(claim, now, arbitrator);
            refund(contract, claim, milestone, settlement.buyerRefundAmount(), now);
            completion.afterSettled(contract, now);
        } else {
            milestone.resumeAfterForceMajeure(claim.previousStatus(), paused,
                    approved ? claim.remainingQuantityKg() : null);
            milestones.update(milestone);
            if (approved) {
                supersedeHeld(claim, now, arbitrator);
            } else {
                reopenHeld(claim, now);
            }
        }
        claims.update(claim.applied(now));
        events.milestoneStatusRequested(contract, milestone, MilestoneStatusMail.FORCE_MAJEURE, null, now);
        log.info("event=force_majeure_applied contractId={} milestoneId={} forceMajeureClaimId={} decision={}"
                        + " remainingKg={} status={} pausedBusinessDays={}", claim.contractId(), claim.milestoneId(),
                claim.forceMajeureClaimId(), claim.decision(), claim.remainingQuantityKg().toPlainString(),
                milestone.status(), paused);
        return true;
    }

    /** The whole locked batch back to the buyer, no fault: remedy.finalized with one PAYMENT_REFUND leg. */
    private void refund(Contract contract, ForceMajeureClaim claim, Milestone milestone, VndAmount amount,
                        Instant now) {
        if (amount.value().signum() == 0) {
            return;
        }
        int settled = (int) milestones.findByContractId(milestone.contractId()).stream()
                .filter(m -> m.status() == MilestoneStatus.SETTLED && !m.milestoneId().equals(milestone.milestoneId()))
                .count();
        VndAmount zero = new VndAmount(BigDecimal.ZERO);
        RemedyDecision decision = new RemedyDecision(UUID.randomUUID().toString(), claim.contractId(),
                claim.forceMajeureClaimId(), milestone.milestoneId(), RemedyStatus.FINALIZED, null, null, null,
                DecisionSource.ARBITRATOR, zero, zero, settled,
                List.of(new RemedyLeg(UUID.randomUUID().toString(), RemedyType.PAYMENT_REFUND,
                        RemedyFundType.MILESTONE_PAYMENT, SignerRole.BUYER, amount)), now, now);
        remedyDecisions.insert(decision);
        events.remedyFinalized(contract, decision, now);
        events.remedyFinalizedRequested(contract, decision, now);
        log.info("event=force_majeure_refund remedyDecisionId={} milestoneId={} amount={}",
                decision.remedyDecisionId(), milestone.milestoneId(), amount.wire());
    }

    private void supersedeHeld(ForceMajeureClaim claim, Instant now, String arbitrator) {
        if (claim.heldBreachCaseId() == null) {
            return;
        }
        BreachCase held = breachCases.findByIdForUpdate(claim.heldBreachCaseId()).orElseThrow();
        remedyDecisions.findByBreachCaseId(held.breachCaseId())
                .filter(d -> d.status() == RemedyStatus.PENDING_CONTEST)
                .ifPresent(d -> remedyDecisions.markSuperseded(d.remedyDecisionId(), now));
        breachCases.update(held.supersedeByForceMajeure(claim.forceMajeureClaimId(), now, arbitrator));
        log.info("event=held_breach_case_superseded breachCaseId={} forceMajeureClaimId={}", held.breachCaseId(),
                claim.forceMajeureClaimId());
    }

    private void reopenHeld(ForceMajeureClaim claim, Instant now) {
        if (claim.heldBreachCaseId() == null) {
            return;
        }
        BreachCase held = breachCases.findByIdForUpdate(claim.heldBreachCaseId()).orElseThrow();
        BreachCase reopened = held.reopenContestWindow(calendar.deadline(now, BreachCase.CONTEST_WINDOW_BUSINESS_DAYS));
        if (reopened != held) {
            breachCases.update(reopened);
        }
        log.info("event=held_breach_case_released breachCaseId={} contestDeadline={}", held.breachCaseId(),
                reopened.contestDeadline());
    }
}
