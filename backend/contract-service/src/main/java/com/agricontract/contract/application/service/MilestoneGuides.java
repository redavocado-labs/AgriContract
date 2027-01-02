package com.agricontract.contract.application.service;

import com.agricontract.calendar.VietnamBusinessDays;
import com.agricontract.contract.application.dto.MilestoneGuideViews.InspectionBlock;
import com.agricontract.contract.application.dto.MilestoneGuideViews.InspectionStatus;
import com.agricontract.contract.application.dto.MilestoneSummary;
import com.agricontract.contract.application.port.MilestoneDeliverySettings;
import com.agricontract.contract.application.port.MilestoneFlagSettings;
import com.agricontract.contract.application.port.MilestoneNotificationSettings;
import com.agricontract.contract.domain.model.Contract;
import com.agricontract.contract.domain.model.inspection.InspectionReport;
import com.agricontract.contract.domain.model.inspection.InspectionReportPurpose;
import com.agricontract.contract.domain.model.inspection.Level15Assignment;
import com.agricontract.contract.domain.model.inspection.Level15Request;
import com.agricontract.contract.domain.model.milestone.Milestone;
import com.agricontract.contract.domain.model.vo.ContractStatus;
import com.agricontract.contract.domain.repository.BreachCaseRepository;
import com.agricontract.contract.domain.repository.ForceMajeureClaimRepository;
import com.agricontract.contract.domain.repository.InspectionReportRepository;
import com.agricontract.contract.domain.repository.Level15AssignmentRepository;
import com.agricontract.contract.domain.repository.Level15RequestRepository;
import com.agricontract.contract.domain.repository.RemedyDecisionRepository;
import com.agricontract.contract.domain.repository.SettlementProposalRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

/**
 * Reads what {@link MilestoneGuide} needs about one milestone. Shared by the milestone detail, the contract read model
 * and the work list (#1051), so they never disagree on whose turn it is. Plain reads, in the caller's transaction.
 */
@Service
@RequiredArgsConstructor
public class MilestoneGuides {
    private final MilestoneSummaries summaries;
    private final BreachCaseRepository breachCases;
    private final ForceMajeureClaimRepository forceMajeureClaims;
    private final InspectionReportRepository reports;
    private final Level15RequestRepository inspectionRequests;
    private final Level15AssignmentRepository assignments;
    private final SettlementProposalRepository proposals;
    private final RemedyDecisionRepository remedyDecisions;
    private final DisputeExitStep exits;
    private final MilestoneDeliverySettings deliverySettings;
    private final MilestoneFlagSettings flagSettings;
    private final MilestoneNotificationSettings notifications;
    private final VietnamBusinessDays calendar;
    private final Clock clock;

    /** @param report the latest confirmed inspection report, null without one */
    public record Loaded(MilestoneSummary summary, MilestoneGuide.Facts facts, InspectionReport report) {
    }

    /** What {@code actorId} sees; someone who is no party of the contract gets facts without a role. */
    public Loaded load(Contract contract, Milestone milestone, String actorId) {
        String milestoneId = milestone.milestoneId();
        MilestoneSummary summary = summaries.of(contract, milestone);
        InspectionReport report = reports.findByMilestoneId(milestoneId).orElse(null);
        MilestoneGuide.Facts facts = new MilestoneGuide.Facts(contract.getStatus() == ContractStatus.ACTIVE,
                contract.getPendingTerminalDecisionId() != null, milestone, contract.roleOf(actorId).orElse(null),
                actorId, Instant.now(clock), summary.effectiveDeliveryDeadline(), summary.fundingCure(),
                deliverySettings.weighCorrectionWindow(), receiveWindowClosesAt(milestone),
                confirmWindowClosesAt(contract, milestone), responseWindowClosesAt(milestone),
                contract.getCoffeeTerms().snapshot().negotiated().toleranceRate(),
                MilestoneCleanSettlement.requiresInspection(contract)
                        && !reports.existsCompleteByMilestoneId(milestoneId),
                inspection(milestoneId, report),
                reports.existsByMilestoneIdAndPurpose(milestoneId, InspectionReportPurpose.CONTEST),
                exits.peek(contract, milestone).orElse(null),
                proposals.findOpenByMilestoneId(milestoneId).orElse(null),
                breachCases.findAllByMilestoneId(milestoneId), forceMajeureClaims.findByMilestoneId(milestoneId),
                remedyDecisions.findCurrentByMilestoneId(milestoneId).orElse(null));
        return new Loaded(summary, facts, report);
    }

    /**
     * The same for a milestone without an open case that is SETTLED or still waits for its funding, without the queries
     * such a milestone never needs. Only for its next step and the work list, not for the actions of its own screen.
     */
    public Loaded idle(Contract contract, Milestone milestone, String actorId) {
        MilestoneSummary summary = summaries.of(contract, milestone);
        return new Loaded(summary, new MilestoneGuide.Facts(contract.getStatus() == ContractStatus.ACTIVE,
                contract.getPendingTerminalDecisionId() != null, milestone, contract.roleOf(actorId).orElse(null),
                actorId, Instant.now(clock), summary.effectiveDeliveryDeadline(), summary.fundingCure(),
                deliverySettings.weighCorrectionWindow(), null, null, null,
                contract.getCoffeeTerms().snapshot().negotiated().toleranceRate(), false, null, false, null, null,
                List.of(), List.of(), null), null);
    }

    /** D125: from then on the seller may report FAILURE_TO_RECEIVE. Null before the weighing. */
    public Instant receiveWindowClosesAt(Milestone milestone) {
        return milestone.sellerWeighing() == null ? null : calendar.deadline(
                milestone.sellerWeighing().firstDeclaredAt(), notifications.buyerReceiveWindowDays());
    }

    /** Null before the receipt. */
    public Instant confirmWindowClosesAt(Contract contract, Milestone milestone) {
        return milestone.buyerReceipt() == null ? null : calendar.deadline(milestone.buyerReceipt().receivedAt(),
                contract.getCoffeeTerms().snapshot().negotiated().buyerConfirmWindowDays());
    }

    /** Null without a flag. */
    public Instant responseWindowClosesAt(Milestone milestone) {
        return milestone.flag() == null ? null : responseWindowClosesAt(milestone.flag().flaggedAt());
    }

    public Instant responseWindowClosesAt(Instant flaggedAt) {
        return calendar.deadline(flaggedAt, flagSettings.sellerResponseWindowDays());
    }

    /** Null when no inspection was ever asked for. */
    private InspectionBlock inspection(String milestoneId, InspectionReport report) {
        Level15Request latest = inspectionRequests.findLatest(milestoneId).orElse(null);
        if (latest == null) {
            return report == null ? null : new InspectionBlock(InspectionStatus.CONFIRMED, null);
        }
        if (!latest.isOpen()) {
            return new InspectionBlock(latest.endReason() == Level15Request.EndReason.REPORTED
                    ? InspectionStatus.CONFIRMED : InspectionStatus.CANCELLED, null);
        }
        // An assignment from before the request belongs to an earlier round.
        Level15Assignment assigned = assignments.findLatest(milestoneId)
                .filter(a -> !a.assignedAt().isBefore(latest.requestedAt())).orElse(null);
        return assigned == null ? new InspectionBlock(InspectionStatus.WAITING_INSPECTOR, null)
                : new InspectionBlock(InspectionStatus.ASSIGNED, assigned.reportDueAt());
    }
}
