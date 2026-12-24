package com.agricontract.contract.application.usecase;

import com.agricontract.contract.application.dto.RemedyDecisionView;
import com.agricontract.calendar.VietnamBusinessDays;
import com.agricontract.contract.application.dto.MilestoneDetailView;
import com.agricontract.contract.application.dto.MilestoneSummary;
import com.agricontract.contract.application.service.MilestoneSummaries;
import com.agricontract.contract.domain.repository.RemedyDecisionRepository;
import com.agricontract.contract.application.port.MilestoneDeliverySettings;
import com.agricontract.contract.application.port.MilestoneFlagSettings;
import com.agricontract.contract.application.port.TransactionRunner;
import com.agricontract.contract.application.service.DisputeExitStep;
import com.agricontract.contract.application.service.MilestoneReadAccess;
import com.agricontract.contract.domain.model.Contract;
import com.agricontract.contract.domain.model.milestone.BuyerReceipt;
import com.agricontract.contract.domain.model.milestone.Milestone;
import com.agricontract.contract.domain.model.milestone.SellerWeighDeclaration;
import com.agricontract.contract.domain.model.milestone.SellerWeighing;
import com.agricontract.contract.domain.model.terms.VndAmount;
import com.agricontract.contract.domain.repository.MilestoneEvidenceRepository;
import com.agricontract.contract.domain.repository.SellerWeighDeclarationRepository;
import com.agricontract.contract.domain.repository.SettlementProposalRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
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
    private final TransactionRunner transactions;

    public MilestoneDetailView execute(String contractId, String milestoneId, String actorId, Set<String> roles) {
        return transactions.inTransaction(() -> {
            MilestoneReadAccess.Readable readable = access.require(contractId, milestoneId, actorId, roles, STAFF);
            Milestone milestone = readable.milestone();
            MilestoneSummary summary = summaries.of(readable.contract(), milestone);
            var claims = forceMajeureClaims.findByMilestoneId(milestoneId);
            return new MilestoneDetailView(contractId, milestone, summary.effectiveUnitPrice(),
                    summary.effectiveDeliveryDeadline(), summary.fundingCure(), sellerDeclaration(milestone),
                    buyerReceipt(milestone, readable.contract()), flag(milestone),
                    evidence.findByMilestoneId(milestoneId), disputeExit(readable.contract(), milestone),
                    remedyDecisions.findCurrentByMilestoneId(milestoneId).map(RemedyDecisionView::from).orElse(null),
                    breachCases.findByMilestoneId(milestoneId).map(c -> c.breachCaseId()).orElse(null),
                    latestClaim(claims), com.agricontract.contract.domain.model.forcemajeure.ForceMajeureClaim
                            .claimsLeft(claims));
        });
    }

    /** D127: the latest claim with its case, null when the milestone has none. */
    private com.agricontract.contract.application.dto.ForceMajeureCommands.ClaimView latestClaim(
            List<com.agricontract.contract.domain.model.forcemajeure.ForceMajeureClaim> claims) {
        if (claims.isEmpty()) {
            return null;
        }
        var latest = claims.get(claims.size() - 1);
        return new com.agricontract.contract.application.dto.ForceMajeureCommands.ClaimView(latest,
                breachCases.findById(latest.forceMajeureClaimId()).orElseThrow());
    }

    /** D92: null outside the moments where a concession or a settlement can end the dispute. */
    private MilestoneDetailView.DisputeExitBlock disputeExit(Contract contract, Milestone milestone) {
        return exits.peek(contract, milestone).map(w -> {
            var open = proposals.findOpenByMilestoneId(milestone.milestoneId()).orElse(null);
            return new MilestoneDetailView.DisputeExitBlock(w.buyerPosition(), refund(milestone, w.buyerPosition()),
                    w.sellerPosition(), refund(milestone, w.sellerPosition()), w.concedeAllowed(),
                    w.settlementAllowed(), open,
                    open == null ? null : refund(milestone, open.agreedSellerEntitlementAmount()));
        }).orElse(null);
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
