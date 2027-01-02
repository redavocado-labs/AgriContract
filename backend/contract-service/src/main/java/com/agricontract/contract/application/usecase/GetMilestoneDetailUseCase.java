package com.agricontract.contract.application.usecase;

import com.agricontract.contract.application.dto.RemedyDecisionView;
import com.agricontract.contract.application.dto.MilestoneDetailView;
import com.agricontract.contract.application.dto.MilestoneGuideViews;
import com.agricontract.contract.application.dto.MilestoneSummary;
import com.agricontract.contract.application.port.MilestoneDeliverySettings;
import com.agricontract.contract.application.port.TransactionRunner;
import com.agricontract.contract.application.service.MilestoneGuide;
import com.agricontract.contract.application.service.MilestoneGuides;
import com.agricontract.contract.domain.repository.BreachCaseRepository;
import com.agricontract.contract.application.service.MilestoneReadAccess;
import com.agricontract.contract.domain.model.milestone.Milestone;
import com.agricontract.contract.domain.model.milestone.SellerWeighDeclaration;
import com.agricontract.contract.domain.model.milestone.SellerWeighing;
import com.agricontract.contract.domain.model.terms.VndAmount;
import com.agricontract.contract.domain.model.dispute.DisputeExitWindow;
import com.agricontract.contract.domain.model.dispute.SettlementProposal;
import com.agricontract.contract.domain.model.forcemajeure.ForceMajeureClaim;
import com.agricontract.contract.domain.model.inspection.InspectionReport;
import com.agricontract.contract.domain.model.quality.MeasurementStatus;
import com.agricontract.contract.domain.model.remedy.RemedyDecision;
import com.agricontract.contract.domain.repository.MilestoneEvidenceRepository;
import com.agricontract.contract.domain.repository.SellerWeighDeclarationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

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
    private final MilestoneGuides guides;
    private final BreachCaseRepository breachCases;
    private final SellerWeighDeclarationRepository declarations;
    private final MilestoneEvidenceRepository evidence;
    private final MilestoneDeliverySettings settings;
    private final TransactionRunner transactions;

    public MilestoneDetailView execute(String contractId, String milestoneId, String actorId, Set<String> roles) {
        return transactions.inTransaction(() -> {
            MilestoneReadAccess.Readable readable = access.require(contractId, milestoneId, actorId, roles, STAFF);
            Milestone milestone = readable.milestone();
            MilestoneGuides.Loaded loaded = guides.load(readable.contract(), milestone, actorId);
            MilestoneSummary summary = loaded.summary();
            MilestoneGuide.Facts facts = loaded.facts();
            RemedyDecision remedy = facts.remedy();
            // #1052: staff get no action and no amount, since they have no role on the contract.
            MilestoneGuideViews.Guide guide = new MilestoneGuideViews.Guide(facts.inspection(),
                    measured(loaded.report()), MilestoneGuide.actions(facts), MilestoneGuide.nextStep(facts),
                    MilestoneGuide.outcomes(facts));
            return new MilestoneDetailView(contractId, milestone, summary.effectiveUnitPrice(),
                    summary.effectiveDeliveryDeadline(), summary.fundingCure(),
                    sellerDeclaration(milestone, facts.receiveClosesAt()),
                    milestone.buyerReceipt() == null ? null : new MilestoneDetailView.BuyerReceiptBlock(
                            milestone.buyerReceipt(), facts.confirmClosesAt()),
                    milestone.flag() == null ? null : new MilestoneDetailView.FlagBlock(milestone.flag(),
                            facts.responseClosesAt()),
                    evidence.findByMilestoneId(milestoneId),
                    disputeExit(milestone, facts.exit(), facts.openProposal()),
                    remedy == null ? null : RemedyDecisionView.from(remedy),
                    breachCases.findByMilestoneId(milestoneId).map(c -> c.breachCaseId()).orElse(null),
                    latestClaim(facts.claims()), ForceMajeureClaim.claimsLeft(facts.claims()), guide);
        });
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

    private MilestoneDetailView.SellerDeclaration sellerDeclaration(Milestone milestone, Instant receiveClosesAt) {
        SellerWeighing weighing = milestone.sellerWeighing();
        if (weighing == null) {
            return null;
        }
        List<SellerWeighDeclaration> history = declarations.findByMilestoneId(milestone.milestoneId());
        return new MilestoneDetailView.SellerDeclaration(history.get(history.size() - 1),
                weighing.firstDeclaredAt().plus(settings.weighCorrectionWindow()), receiveClosesAt);
    }
}
