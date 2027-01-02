package com.agricontract.contract.application.service;

import com.agricontract.calendar.VietnamBusinessDays;
import com.agricontract.contract.application.dto.MilestoneGuideViews.Action;
import com.agricontract.contract.application.dto.MilestoneGuideViews.Choice;
import com.agricontract.contract.application.dto.MilestoneGuideViews.InspectionBlock;
import com.agricontract.contract.application.dto.MilestoneGuideViews.NextStep;
import com.agricontract.contract.application.dto.MilestoneGuideViews.Outcome;
import com.agricontract.contract.application.dto.MilestoneGuideViews.StepType;
import com.agricontract.contract.application.dto.MilestoneGuideViews.WaitingOn;
import com.agricontract.contract.domain.model.breach.BreachCase;
import com.agricontract.contract.domain.model.breach.BreachCaseStatus;
import com.agricontract.contract.domain.model.breach.BreachReasonCode;
import com.agricontract.contract.domain.model.breach.ContestStatus;
import com.agricontract.contract.domain.model.consent.SignerRole;
import com.agricontract.contract.domain.model.dispute.DisputeExitWindow;
import com.agricontract.contract.domain.model.dispute.SettlementProposal;
import com.agricontract.contract.domain.model.forcemajeure.ForceMajeureClaim;
import com.agricontract.contract.domain.model.milestone.CleanSettlement;
import com.agricontract.contract.domain.model.milestone.FlagIssueType;
import com.agricontract.contract.domain.model.milestone.FundingCure;
import com.agricontract.contract.domain.model.milestone.FundingCureStatus;
import com.agricontract.contract.domain.model.milestone.Milestone;
import com.agricontract.contract.domain.model.milestone.MilestoneStatus;
import com.agricontract.contract.domain.model.milestone.SellerSilenceSettlement;
import com.agricontract.contract.domain.model.remedy.RemedyDecision;
import com.agricontract.contract.domain.model.remedy.RemedyStatus;
import com.agricontract.contract.domain.model.terms.VndAmount;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * What the caller may do on a milestone now, who it waits for, and what each choice would pay (#1052). Pure: it reads
 * {@link Facts} only. Each condition repeats the guard of the command it stands for, so a button the screen shows is
 * one the command accepts at that moment; the command still decides.
 */
public final class MilestoneGuide {
    private final Facts f;
    private final Milestone m;

    private MilestoneGuide(Facts facts) {
        this.f = facts;
        this.m = facts.milestone();
    }

    /**
     * @param active            the contract is ACTIVE
     * @param terminating       it waits for the money of a terminal decision (CONTRACT_TERMINATING on every command)
     * @param role              the caller's side, null for staff
     * @param inspectionPending the terms require a report before settlement and none is complete (D77)
     * @param contestReported   the contest's second report is stored
     * @param exit              D92: the dispute exit window, null outside one
     * @param cases             every breach case of the milestone, oldest first
     * @param claims            every force majeure claim of the milestone, oldest first
     */
    public record Facts(boolean active, boolean terminating, Milestone milestone, SignerRole role, String actorId,
                        Instant now, LocalDate deliveryDeadline, FundingCure cure, Duration correctionWindow,
                        Instant receiveClosesAt, Instant confirmClosesAt, Instant responseClosesAt,
                        BigDecimal toleranceRate, boolean inspectionPending, InspectionBlock inspection,
                        boolean contestReported, DisputeExitWindow exit, SettlementProposal openProposal,
                        List<BreachCase> cases, List<ForceMajeureClaim> claims, RemedyDecision remedy) {
    }

    public static List<Action> actions(Facts facts) {
        return new MilestoneGuide(facts).actions();
    }

    /** Null when nothing is waited for: the contract is over or the milestone is settled, with no open case. */
    public static NextStep nextStep(Facts facts) {
        return new MilestoneGuide(facts).nextStep();
    }

    /** D188: the soonest end of a contest window this caller may still use, null without one. */
    public static Instant contestDeadline(Facts facts) {
        MilestoneGuide guide = new MilestoneGuide(facts);
        return !guide.actions().contains(Action.CONTEST) ? null : facts.cases().stream().filter(guide::contestable)
                .map(BreachCase::contestDeadline).min(Instant::compareTo).orElse(null);
    }

    public static List<Outcome> outcomes(Facts facts) {
        return new MilestoneGuide(facts).outcomes();
    }

    private List<Action> actions() {
        List<Action> can = new ArrayList<>();
        if (f.role() == null || (f.active() && f.terminating())) {
            return can;
        }
        if (!f.active()) {
            // A case may be decided after the contract ended (reputation only): its contest window still counts.
            contestActions(can);
            return can;
        }
        boolean seller = f.role() == SignerRole.SELLER;
        boolean buyer = !seller;
        add(can, Action.WEIGH, seller && m.status() == MilestoneStatus.IN_PROGRESS
                && !undecided(BreachReasonCode.NON_DELIVERY));
        add(can, Action.CORRECT_WEIGHT, seller && m.isCorrectable(f.now(), f.correctionWindow())
                && !undecided(BreachReasonCode.NON_DELIVERY));
        add(can, Action.RECEIVE, buyer && m.status() == MilestoneStatus.SELLER_WEIGHED
                && !undecided(BreachReasonCode.FAILURE_TO_RECEIVE));
        add(can, Action.CONFIRM, buyer && m.status() == MilestoneStatus.BUYER_RECEIVED && !f.inspectionPending());
        add(can, Action.FLAG, buyer && m.status() == MilestoneStatus.BUYER_RECEIVED && before(f.confirmClosesAt()));
        add(can, Action.RESPOND_TO_FLAG, seller && m.status() == MilestoneStatus.AWAITING_SELLER_RESPONSE
                && before(f.responseClosesAt()));
        SettlementProposal open = f.openProposal();
        boolean settle = f.exit() != null && f.exit().settlementAllowed();
        add(can, Action.CONCEDE, f.exit() != null && f.exit().concedeAllowed());
        add(can, Action.PROPOSE_SETTLEMENT, settle && open == null);
        add(can, Action.CONFIRM_SETTLEMENT, settle && open != null && open.proposedByRole() != f.role());
        add(can, Action.WITHDRAW_SETTLEMENT, open != null);
        contestActions(can);
        add(can, Action.CLAIM_FORCE_MAJEURE, seller && (m.status() == MilestoneStatus.CREATED
                || m.status() == MilestoneStatus.IN_PROGRESS || m.status() == MilestoneStatus.SELLER_WEIGHED)
                && ForceMajeureClaim.claimsLeft(f.claims()) > 0);
        // D125: some reasons need more (a passed deadline), but each side always has one it may report.
        add(can, Action.REPORT_BREACH, m.status() != MilestoneStatus.CREATED
                && m.status() != MilestoneStatus.CONTESTED && m.status() != MilestoneStatus.AWAITING_SELLER_RESPONSE
                && m.status() != MilestoneStatus.FORCE_MAJEURE_PENDING_REVIEW
                && f.cases().stream().noneMatch(BreachCase::undecided));
        return can;
    }

    private void contestActions(List<Action> can) {
        add(can, Action.CONTEST, f.cases().stream().anyMatch(this::contestable));
        add(can, Action.ADD_CONTEST_EVIDENCE, f.cases().stream().anyMatch(this::takesContestEvidence));
    }

    private boolean contestable(BreachCase c) {
        return c.contestStatus() == ContestStatus.OPEN && c.contestDeadline() != null && before(c.contestDeadline())
                && contester(c) == f.role() && !heldByForceMajeure(c);
    }

    private boolean takesContestEvidence(BreachCase c) {
        if (c.contestStatus() != ContestStatus.CONTESTED || !Objects.equals(f.actorId(), c.contestedByActorId())
                || c.contestEvidenceFileIds().size() >= BreachCase.MAX_CONTEST_EVIDENCE) {
            return false;
        }
        return c.decidedOnRecord() || c.forceMajeure() ? c.status() == BreachCaseStatus.UNDER_REVIEW
                : !f.contestReported();
    }

    /** D127: a claim under review holds the decision of an earlier delivery report until it is applied. */
    private boolean heldByForceMajeure(BreachCase c) {
        return f.claims().stream().anyMatch(claim -> c.breachCaseId().equals(claim.heldBreachCaseId())
                && claim.appliedAt() == null);
    }

    /** The party the decision goes against, the only one who may contest it. */
    private SignerRole contester(BreachCase c) {
        if (!c.forceMajeure()) {
            return c.finalBreachingRole();
        }
        return f.claims().stream().filter(claim -> claim.forceMajeureClaimId().equals(c.breachCaseId()))
                .filter(claim -> claim.decision() != null).map(claim -> claim.decision().contester()).findFirst()
                .orElse(null);
    }

    private NextStep nextStep() {
        if (!f.active()) {
            return undecidedCase();
        }
        if (f.terminating()) {
            return new NextStep(WaitingOn.SYSTEM, StepType.REFUND, null);
        }
        return switch (m.status()) {
            case CREATED -> funding();
            case IN_PROGRESS -> undecided(BreachReasonCode.NON_DELIVERY) ? undecidedCase()
                    : new NextStep(WaitingOn.SELLER, StepType.WEIGH, endOf(f.deliveryDeadline()));
            case SELLER_WEIGHED -> undecided(BreachReasonCode.FAILURE_TO_RECEIVE) ? undecidedCase()
                    : new NextStep(WaitingOn.BUYER, StepType.RECEIVE, f.receiveClosesAt());
            case BUYER_RECEIVED -> f.inspectionPending() ? inspectionStep()
                    : new NextStep(WaitingOn.BUYER, StepType.CONFIRM_OR_FLAG, f.confirmClosesAt());
            case AWAITING_SELLER_RESPONSE ->
                    new NextStep(WaitingOn.SELLER, StepType.RESPOND_TO_FLAG, f.responseClosesAt());
            case CONTESTED -> m.flag() == null ? null : f.cases().stream()
                    .filter(c -> c.breachCaseId().equals(m.flag().breachCaseId())).findFirst().map(this::caseStep)
                    .orElse(null);
            case FORCE_MAJEURE_PENDING_REVIEW -> f.cases().stream().filter(BreachCase::forceMajeure)
                    .reduce((first, second) -> second).map(this::caseStep)
                    .orElse(new NextStep(WaitingOn.SYSTEM, StepType.DECISION, null));
            case SETTLED -> undecidedCase();
        };
    }

    private NextStep funding() {
        return switch (m.fundingStatus()) {
            case NOT_REQUESTED -> new NextStep(WaitingOn.BUYER, StepType.FUNDING,
                    m.fundingScheduledDate().atStartOfDay(VietnamBusinessDays.ICT).toInstant());
            case FUNDING_PENDING, LOCKED -> new NextStep(WaitingOn.SYSTEM, StepType.FUNDING, null);
            case FUNDING_FAILED -> {
                if (f.cure() == null) {
                    yield new NextStep(WaitingOn.OPERATOR, StepType.FUNDING, null);
                }
                // D117: paused while the failure is the platform's; once decided, the contract's ending takes over.
                yield f.cure().status() == FundingCureStatus.RUNNING
                        ? new NextStep(WaitingOn.BUYER, StepType.CURE_FUNDING, f.cure().shownDeadline())
                        : new NextStep(WaitingOn.SYSTEM, f.cure().status() == FundingCureStatus.PAUSED
                                ? StepType.CURE_FUNDING : StepType.REFUND, null);
            }
        };
    }

    private NextStep undecidedCase() {
        return f.cases().stream().filter(c -> c.undecided() || awaitsContestReport(c))
                .reduce((first, second) -> second).map(this::caseStep).orElse(null);
    }

    private NextStep caseStep(BreachCase c) {
        if (c.status() != BreachCaseStatus.RESOLVED) {
            boolean toInspect = !c.decidedOnRecord() && !c.forceMajeure() && c.computedResolution() == null
                    && f.inspection() != null && f.inspection().open();
            return toInspect ? inspectionStep() : new NextStep(WaitingOn.ARBITRATOR, StepType.DECISION, null);
        }
        if (c.contestStatus() == ContestStatus.OPEN) {
            SignerRole by = contester(c);
            return new NextStep(by == null ? WaitingOn.SYSTEM : WaitingOn.valueOf(by.name()), StepType.CONTEST_WINDOW,
                    c.contestDeadline());
        }
        if (awaitsContestReport(c)) {
            return inspectionStep();
        }
        return c.forceMajeure() ? new NextStep(WaitingOn.SYSTEM, StepType.DECISION, null) : null;
    }

    /** D85: contested, and the first decision is not replaced or finalized yet. */
    private boolean awaitsContestReport(BreachCase c) {
        return c.status() == BreachCaseStatus.RESOLVED && c.contestStatus() == ContestStatus.CONTESTED
                && f.remedy() != null && c.breachCaseId().equals(f.remedy().breachCaseId())
                && f.remedy().status() == RemedyStatus.PENDING_CONTEST;
    }

    private NextStep inspectionStep() {
        return new NextStep(WaitingOn.INSPECTOR, StepType.INSPECTION,
                f.inspection() == null ? null : f.inspection().reportDueAt());
    }

    private List<Outcome> outcomes() {
        List<Outcome> outcomes = new ArrayList<>();
        List<Action> can = actions();
        if (can.contains(Action.CONFIRM)) {
            CleanSettlement.Result clean = CleanSettlement.compute(m.sellerWeighing().declaredWeight(),
                    m.buyerReceipt().receivedWeight(), f.toleranceRate(), m.effectiveUnitPrice(), m.batchAmount());
            outcomes.add(new Outcome(Choice.CONFIRM, clean.sellerAmount(), clean.buyerRefund()));
            // Silence until the window closes settles the same way (AutoConfirmMilestonesUseCase).
            outcomes.add(new Outcome(Choice.NO_RESPONSE, clean.sellerAmount(), clean.buyerRefund()));
        }
        // A silent QUALITY flag goes to an inspection (D82): no amount to show.
        if (can.contains(Action.RESPOND_TO_FLAG) && m.flag().issueType() == FlagIssueType.QUANTITY) {
            CleanSettlement.Result silent = SellerSilenceSettlement.compute(m.buyerReceipt().receivedWeight(),
                    m.effectiveUnitPrice(), m.batchAmount());
            outcomes.add(new Outcome(Choice.NO_RESPONSE, silent.sellerAmount(), silent.buyerRefund()));
        }
        if (can.contains(Action.CONCEDE)) {
            var agreed = f.exit().concession(f.role());
            outcomes.add(new Outcome(Choice.CONCEDE, agreed.sellerEntitlementAmount(), agreed.buyerRefundAmount()));
        }
        if (can.contains(Action.CONFIRM_SETTLEMENT)) {
            VndAmount agreed = f.openProposal().agreedSellerEntitlementAmount();
            outcomes.add(new Outcome(Choice.CONFIRM_SETTLEMENT, agreed,
                    new VndAmount(m.batchAmount().value().subtract(agreed.value()))));
        }
        return outcomes;
    }

    private boolean undecided(BreachReasonCode reason) {
        return f.cases().stream().anyMatch(c -> c.breachReasonCode() == reason && c.undecided());
    }

    private boolean before(Instant deadline) {
        return deadline != null && f.now().isBefore(deadline);
    }

    /** The last moment of that day in Vietnam, as VietnamBusinessDays.deadline gives it. */
    private static Instant endOf(LocalDate day) {
        return day.plusDays(1).atStartOfDay(VietnamBusinessDays.ICT).toInstant().minusMillis(1);
    }

    private static void add(List<Action> actions, Action action, boolean allowed) {
        if (allowed) {
            actions.add(action);
        }
    }
}
