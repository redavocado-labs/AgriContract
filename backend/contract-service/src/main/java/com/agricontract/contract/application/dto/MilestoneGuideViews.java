package com.agricontract.contract.application.dto;

import com.agricontract.contract.domain.model.terms.VndAmount;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/** The blocks of getMilestoneDetail that tell the reader where the milestone stands and what comes next (#1052). */
public final class MilestoneGuideViews {
    private MilestoneGuideViews() {
    }

    /** availableActions this service can offer; price adjustment and shipment come with their own issues. */
    public enum Action {
        WEIGH, CORRECT_WEIGHT, RECEIVE, CONFIRM, FLAG, RESPOND_TO_FLAG, CONCEDE, PROPOSE_SETTLEMENT,
        CONFIRM_SETTLEMENT, WITHDRAW_SETTLEMENT, CONTEST, ADD_CONTEST_EVIDENCE, CLAIM_FORCE_MAJEURE, REPORT_BREACH
    }

    public enum WaitingOn {
        BUYER, SELLER, BOTH, SYSTEM, INSPECTOR, ARBITRATOR, OPERATOR
    }

    /** BOTH and the first four types belong to a contract (ContractGuide), never to a milestone. */
    public enum StepType {
        SIGN, DEPOSIT_LOCK, CONFIRM_TERMINATION, CONFIRM_REPLACEMENT,
        FUNDING, CURE_FUNDING, WEIGH, RECEIVE, CONFIRM_OR_FLAG, RESPOND_TO_FLAG, INSPECTION, DECISION,
        CONTEST_WINDOW, REFUND
    }

    /** dueAt is null when nothing ends the wait by itself. */
    public record NextStep(WaitingOn waitingOn, StepType type, Instant dueAt) {
    }

    public enum Choice {
        CONFIRM, CONCEDE, NO_RESPONSE, CONFIRM_SETTLEMENT
    }

    /** What one choice would pay, computed by the code that settles it. */
    public record Outcome(Choice choice, VndAmount sellerAmount, VndAmount buyerRefundAmount) {
    }

    public enum InspectionStatus {
        WAITING_INSPECTOR, ASSIGNED, CONFIRMED, CANCELLED
    }

    /** The latest Level 1.5 inspection. reportDueAt is set only while an inspector is assigned. */
    public record InspectionBlock(InspectionStatus status, Instant reportDueAt) {
        public boolean open() {
            return status == InspectionStatus.WAITING_INSPECTOR || status == InspectionStatus.ASSIGNED;
        }
    }

    /** The latest confirmed report that measured everything. */
    public record MeasuredBlock(BigDecimal measuredKg, BigDecimal acceptedKg, BigDecimal moisturePercent,
                                BigDecimal foreignMatterPercent, BigDecimal blackBrokenBeansPercent) {
    }

    public record Guide(InspectionBlock inspection, MeasuredBlock measured, List<Action> availableActions,
                        NextStep nextStep, List<Outcome> outcomePreview) {
    }
}
