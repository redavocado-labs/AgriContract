package com.agricontract.contract.application.dto;

import com.agricontract.contract.domain.model.dispute.SettlementProposal;
import com.agricontract.contract.domain.model.milestone.BuyerReceipt;
import com.agricontract.contract.domain.model.milestone.Milestone;
import com.agricontract.contract.domain.model.milestone.MilestoneEvidenceFile;
import com.agricontract.contract.domain.model.milestone.MilestoneFlag;
import com.agricontract.contract.domain.model.milestone.SellerWeighDeclaration;
import com.agricontract.contract.domain.model.terms.VndAmount;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * getMilestoneDetail (D84, design §3.2.3): the milestone and what has happened on it, every deadline computed here.
 * The settlement and the breach case id are read from the milestone itself (null until SETTLED / contested).
 *
 * @param effectiveUnitPrice the milestone's own price once funding was requested, the signed price before
 * @param fundingCure        the buyer's cure window when one is shown (#239), else null
 * @param sellerDeclaration  the declaration in force, null before the seller weighed
 * @param buyerReceipt       null until the buyer recorded receipt
 * @param disputeExit        D92: the positions and what the parties may do, null outside an exit moment
 * @param breachCaseId       D125: the milestone's latest breach case, whoever opened it, null when none
 * @param forceMajeure       D127: the milestone's latest force majeure claim, null when none
 * @param forceMajeureClaimsLeft D127: claims the seller may still file on the milestone
 * @param guide              #1052: the inspection, and for this caller the actions, the next step and the amounts
 */
public record MilestoneDetailView(String contractId, Milestone milestone, VndAmount effectiveUnitPrice,
                                  LocalDate effectiveDeliveryDeadline,
                                  com.agricontract.contract.domain.model.milestone.FundingCure fundingCure,
                                  SellerDeclaration sellerDeclaration,
                                  BuyerReceiptBlock buyerReceipt, FlagBlock flag,
                                  List<MilestoneEvidenceFile> evidence, DisputeExitBlock disputeExit,
                                  RemedyDecisionView remedyDecision,
                                  String breachCaseId, ForceMajeureCommands.ClaimView forceMajeure,
                                  int forceMajeureClaimsLeft, MilestoneGuideViews.Guide guide) {

    /**
     * D92 (MilestoneDisputeExitView): openProposal is null when no settlement proposal is open. D99: each refund is the
     * locked batch minus the seller amount next to it, computed here so the FE never does money arithmetic.
     */
    public record DisputeExitBlock(VndAmount buyerPosition, VndAmount buyerPositionRefund, VndAmount sellerPosition,
                                   VndAmount sellerPositionRefund, boolean concedeAllowed, boolean settlementAllowed,
                                   SettlementProposal openProposal, VndAmount openProposalRefund) {
    }

    /** confirmWindowClosesAt = receivedAt + buyerConfirmWindowDays business days (D76). */
    public record BuyerReceiptBlock(BuyerReceipt receipt, Instant confirmWindowClosesAt) {
    }

    /** sellerResponseWindowClosesAt = flaggedAt + sellerResponseWindowDays business days (D80, D82); null block until flagged. */
    public record FlagBlock(MilestoneFlag flag, Instant sellerResponseWindowClosesAt) {
    }

    /** correctionWindowClosesAt = first declaration + the window (D75); a correction never moves it. */
    public record SellerDeclaration(SellerWeighDeclaration declaration, Instant correctionWindowClosesAt,
                                    Instant buyerReceiveWindowClosesAt) {
    }
}
