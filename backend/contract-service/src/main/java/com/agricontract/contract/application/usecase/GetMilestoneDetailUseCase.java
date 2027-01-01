package com.agricontract.contract.application.usecase;

import com.agricontract.contract.application.dto.RemedyDecisionView;
import com.agricontract.calendar.VietnamBusinessDays;
import com.agricontract.contract.application.dto.MilestoneDetailView;
import com.agricontract.contract.application.dto.MilestoneGuideViews;
import com.agricontract.contract.application.dto.MilestoneSummary;
import com.agricontract.contract.application.service.MilestoneSummaries;
import com.agricontract.contract.domain.repository.RemedyDecisionRepository;
import com.agricontract.contract.application.port.MilestoneDeliverySettings;
import com.agricontract.contract.application.port.MilestoneFlagSettings;
import com.agricontract.contract.application.port.TransactionRunner;
import com.agricontract.contract.application.service.DisputeExitStep;
import com.agricontract.contract.application.service.MilestoneCleanSettlement;
import com.agricontract.contract.application.service.MilestoneGuide;
import com.agricontract.contract.application.service.MilestoneReadAccess;
import com.agricontract.contract.domain.model.Contract;
import com.agricontract.contract.domain.model.milestone.BuyerReceipt;
import com.agricontract.contract.domain.model.milestone.Milestone;
import com.agricontract.contract.domain.model.milestone.SellerWeighDeclaration;
import com.agricontract.contract.domain.model.milestone.SellerWeighing;
import com.agricontract.contract.domain.model.terms.VndAmount;
import com.agricontract.contract.domain.model.breach.BreachCase;
import com.agricontract.contract.domain.model.consent.SignerRole;
import com.agricontract.contract.domain.model.dispute.DisputeExitWindow;
import com.agricontract.contract.domain.model.dispute.SettlementProposal;
import com.agricontract.contract.domain.model.forcemajeure.ForceMajeureClaim;
import com.agricontract.contract.domain.model.inspection.InspectionReport;
import com.agricontract.contract.domain.model.inspection.InspectionReportPurpose;
import com.agricontract.contract.domain.model.inspection.Level15Assignment;
import com.agricontract.contract.domain.model.inspection.Level15Request;
import com.agricontract.contract.domain.model.quality.MeasurementStatus;
import com.agricontract.contract.domain.model.remedy.RemedyDecision;
import com.agricontract.contract.domain.model.vo.ContractStatus;
import com.agricontract.contract.domain.repository.InspectionReportRepository;
import com.agricontract.contract.domain.repository.Level15AssignmentRepository;
import com.agricontract.contract.domain.repository.Level15RequestRepository;
import com.agricontract.contract.domain.repository.MilestoneEvidenceRepository;
import com.agricontract.contract.domain.repository.SellerWeighDeclarationRepository;
import com.agricontract.contract.domain.repository.SettlementProposalRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Set;

/**
 * getMilestoneDetail (D84, design §3.2.3). BUYER/SELLER of the contract, ARBITRATOR and OPERATOR. One read
 * transaction so the milestone, its declaration and its files are one consistent snapshot.
 */
@Service
@RequiredArgsConstructor
public class GetMilestoneDetailUseCase {
    static final Set<String> STAFF = Set.of("ARBITRATOR", "OPERATOR");

    private final MilestoneReadAccess access;
    private final com.agricontract.contract.domain.repository.BreachCaseRepository breachCases;
    private final SellerWeighDeclarationRepository declarations;
    private final MilestoneEvidenceRepository evidence;
    private final MilestoneDeliverySettings settings;
    private final MilestoneFlagSettings flagSettings;
    private final VietnamBusinessDays calendar;
    private final DisputeExitStep exits;
    private final SettlementProposalRepository proposals;
    private final RemedyDecisionRepository remedyDecisions;
    private final MilestoneSummaries summaries;
    private final com.agricontract.contract.application.port.MilestoneNotificationSettings notifications;
    private final com.agricontract.contract.domain.repository.ForceMajeureClaimRepository forceMajeureClaims;
    private final InspectionReportRepository reports;
    private final Level15RequestRepository inspectionRequests;
    private final Level15AssignmentRepository assignments;
    private final TransactionRunner transactions;
    private final Clock clock;

    public MilestoneDetailView execute(String contractId, String milestoneId, String actorId, Set<String> roles) {
        return transactions.inTransaction(() -> {
            MilestoneReadAccess.Readable readable = access.require(contractId, milestoneId, actorId, roles, STAFF);
            Milestone milestone = readable.milestone();
            MilestoneSummary summary = summaries.of(readable.contract(), milestone);
            var claims = forceMajeureClaims.findByMilestoneId(milestoneId);
            MilestoneDetailView.SellerDeclaration declaration = sellerDeclaration(milestone);
            MilestoneDetailView.BuyerReceiptBlock receipt = buyerReceipt(milestone, readable.contract());
            MilestoneDetailView.FlagBlock flag = flag(milestone);
            DisputeExitWindow exit = exits.peek(readable.contract(), milestone).orElse(null);
            SettlementProposal open = proposals.findOpenByMilestoneId(milestoneId).orElse(null);
            RemedyDecision remedy = remedyDecisions.findCurrentByMilestoneId(milestoneId).orElse(null);
            List<BreachCase> cases = breachCases.findAllByMilestoneId(milestoneId);
            return new MilestoneDetailView(contractId, milestone, summary.effectiveUnitPrice(),
                    summary.effectiveDeliveryDeadline(), summary.fundingCure(), declaration, receipt, flag,
                    evidence.findByMilestoneId(milestoneId), disputeExit(milestone, exit, open),
                    remedy == null ? null : RemedyDecisionView.from(remedy),
                    breachCases.findByMilestoneId(milestoneId).map(c -> c.breachCaseId()).orElse(null),
                    latestClaim(claims), ForceMajeureClaim.claimsLeft(claims),
                    guide(readable.contract(), summary, actorId, declaration, receipt, flag, exit, open, cases, claims,
                            remedy));
        });
    }

    /** #1052: what the milestone waits for, and what this caller may do; staff get no action and no amount. */
    private MilestoneGuideViews.Guide guide(Contract contract, MilestoneSummary summary, String actorId,
                                            MilestoneDetailView.SellerDeclaration declaration, MilestoneDetailView.BuyerReceiptBlock receipt, MilestoneDetailView.FlagBlock flag,
                                            DisputeExitWindow exit, SettlementProposal open, List<BreachCase> cases,
                                            List<ForceMajeureClaim> claims, RemedyDecision remedy) {
        Milestone milestone = summary.milestone();
        String milestoneId = milestone.milestoneId();
        SignerRole role = contract.roleOf(actorId).orElse(null);
        InspectionReport report = reports.findByMilestoneId(milestoneId).orElse(null);
        MilestoneGuideViews.InspectionBlock inspection = inspection(milestoneId, report);
        MilestoneGuide.Facts facts = new MilestoneGuide.Facts(contract.getStatus() == ContractStatus.ACTIVE,
                contract.getPendingTerminalDecisionId() != null, milestone, role, actorId, Instant.now(clock),
                summary.effectiveDeliveryDeadline(), summary.fundingCure(), settings.weighCorrectionWindow(),
                declaration == null ? null : declaration.buyerReceiveWindowClosesAt(),
                receipt == null ? null : receipt.confirmWindowClosesAt(),
                flag == null ? null : flag.sellerResponseWindowClosesAt(),
                contract.getCoffeeTerms().snapshot().negotiated().toleranceRate(),
                MilestoneCleanSettlement.requiresInspection(contract)
                        && !reports.existsCompleteByMilestoneId(milestoneId),
                inspection, reports.existsByMilestoneIdAndPurpose(milestoneId, InspectionReportPurpose.CONTEST), exit,
                open, cases, claims, remedy);
        return new MilestoneGuideViews.Guide(inspection, measured(report), MilestoneGuide.actions(facts),
                MilestoneGuide.nextStep(facts), MilestoneGuide.outcomes(facts));
    }

    /** Null when no inspection was ever asked for. */
    private MilestoneGuideViews.InspectionBlock inspection(String milestoneId, InspectionReport report) {
        Level15Request latest = inspectionRequests.findLatest(milestoneId).orElse(null);
        if (latest == null) {
            return report == null ? null
                    : new MilestoneGuideViews.InspectionBlock(MilestoneGuideViews.InspectionStatus.CONFIRMED, null);
        }
        if (!latest.isOpen()) {
            return new MilestoneGuideViews.InspectionBlock(latest.endReason() == Level15Request.EndReason.REPORTED
                    ? MilestoneGuideViews.InspectionStatus.CONFIRMED : MilestoneGuideViews.InspectionStatus.CANCELLED,
                    null);
        }
        // An assignment from before the request belongs to an earlier round.
        Level15Assignment assigned = assignments.findLatest(milestoneId)
                .filter(a -> !a.assignedAt().isBefore(latest.requestedAt())).orElse(null);
        return assigned == null
                ? new MilestoneGuideViews.InspectionBlock(MilestoneGuideViews.InspectionStatus.WAITING_INSPECTOR, null)
                : new MilestoneGuideViews.InspectionBlock(MilestoneGuideViews.InspectionStatus.ASSIGNED,
                        assigned.reportDueAt());
    }

    private static MilestoneGuideViews.MeasuredBlock measured(InspectionReport report) {
        if (report == null || report.measurementStatus() != MeasurementStatus.COMPLETE
                || report.actualMetrics() == null) {
            return null;
        }
        var metrics = report.actualMetrics();
        return new MilestoneGuideViews.MeasuredBlock(report.measuredQuantityKg(), report.acceptedQuantityKg(),
                metrics.moisturePercent(), metrics.foreignMatterPercent(), metrics.blackBrokenBeansPercent());
    }

    /** D127: the latest claim with its case, null when the milestone has none. */
    private com.agricontract.contract.application.dto.ForceMajeureCommands.ClaimView latestClaim(
            List<ForceMajeureClaim> claims) {
        if (claims.isEmpty()) {
            return null;
        }
        var latest = claims.get(claims.size() - 1);
        return new com.agricontract.contract.application.dto.ForceMajeureCommands.ClaimView(latest,
                breachCases.findById(latest.forceMajeureClaimId()).orElseThrow());
    }

    /** D92: null outside the moments where a concession or a settlement can end the dispute. */
    private MilestoneDetailView.DisputeExitBlock disputeExit(Milestone milestone, DisputeExitWindow w,
                                                             SettlementProposal open) {
        if (w == null) {
            return null;
        }
        return new MilestoneDetailView.DisputeExitBlock(w.buyerPosition(), refund(milestone, w.buyerPosition()),
                w.sellerPosition(), refund(milestone, w.sellerPosition()), w.concedeAllowed(), w.settlementAllowed(),
                open, open == null ? null : refund(milestone, open.agreedSellerEntitlementAmount()));
    }

    /** D99: what goes back to the buyer when the seller gets {@code sellerAmount} of the locked batch. */
    private static VndAmount refund(Milestone milestone, VndAmount sellerAmount) {
        if (milestone.batchAmount() == null) {
            throw new IllegalStateException("Milestone " + milestone.milestoneId() + " in a dispute has no locked batch");
        }
        return new VndAmount(milestone.batchAmount().value().subtract(sellerAmount.value()));
    }

    private MilestoneDetailView.SellerDeclaration sellerDeclaration(Milestone milestone) {
        SellerWeighing weighing = milestone.sellerWeighing();
        if (weighing == null) {
            return null;
        }
        List<SellerWeighDeclaration> history = declarations.findByMilestoneId(milestone.milestoneId());
        SellerWeighDeclaration inForce = history.get(history.size() - 1);
        // D125: from buyerReceiveWindowClosesAt the seller may report FAILURE_TO_RECEIVE.
        return new MilestoneDetailView.SellerDeclaration(inForce,
                weighing.firstDeclaredAt().plus(settings.weighCorrectionWindow()),
                calendar.deadline(weighing.firstDeclaredAt(), notifications.buyerReceiveWindowDays()));
    }

    private MilestoneDetailView.FlagBlock flag(Milestone milestone) {
        if (milestone.flag() == null) {
            return null;
        }
        return new MilestoneDetailView.FlagBlock(milestone.flag(),
                calendar.deadline(milestone.flag().flaggedAt(), flagSettings.sellerResponseWindowDays()));
    }

    private MilestoneDetailView.BuyerReceiptBlock buyerReceipt(Milestone milestone, Contract contract) {
        BuyerReceipt receipt = milestone.buyerReceipt();
        if (receipt == null) {
            return null;
        }
        int days = contract.getCoffeeTerms().snapshot().negotiated().buyerConfirmWindowDays();
        return new MilestoneDetailView.BuyerReceiptBlock(receipt, calendar.deadline(receipt.receivedAt(), days));
    }
}
