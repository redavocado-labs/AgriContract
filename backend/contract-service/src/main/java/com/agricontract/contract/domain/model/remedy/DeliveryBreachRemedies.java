package com.agricontract.contract.domain.model.remedy;

import com.agricontract.contract.domain.model.breach.BreachCase;
import com.agricontract.contract.domain.model.breach.BreachCaseStatus;
import com.agricontract.contract.domain.model.breach.BreachReasonCode;
import com.agricontract.contract.domain.model.breach.ContestStatus;
import com.agricontract.contract.domain.model.consent.SignerRole;
import com.agricontract.contract.domain.model.milestone.Milestone;
import com.agricontract.contract.domain.model.terms.ContractTermsSnapshot;
import com.agricontract.contract.domain.model.terms.VndAmount;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * The RemedyDecision of a #240 case (D125), decided on the milestone's record with no inspection. Pure: no clock, no
 * repository; ids come from the supplier. Returns null when the decision moves nothing and blames nobody.
 * <ul>
 *   <li>NON_DELIVERY: nothing was delivered, so the whole batch goes back to the buyer. With the seller at fault, the
 *       contractual penalty sellerPenaltyRate x effectiveUnitPrice x committedQuantity is taken from what is left of
 *       the seller deposit; the rest is penaltyDebtAmount, evidence only.</li>
 *   <li>FAILURE_TO_RECEIVE: the buyer at fault pays the seller min(batch, sellerDeclaredWeight x effectiveUnitPrice)
 *       and gets the rest back, with no money penalty (reputation only). The seller at fault is treated as
 *       NON_DELIVERY. No fault: nothing moves, the milestone carries on.</li>
 *   <li>SHORTFALL: the milestone is already SETTLED. The seller at fault pays the penalty on the missing part only,
 *       sellerPenaltyRate x effectiveUnitPrice x (committedQuantity - sellerDeclaredWeight) (LTM 301).</li>
 *   <li>LATE_DELIVERY, SIDE_SELLING, WRONGFUL_REJECTION (option C): fault and reputation only, no leg.</li>
 * </ul>
 * A decision with fault waits PENDING_CONTEST unless the case was already contested; that decision is final.
 */
public final class DeliveryBreachRemedies {
    private final Supplier<String> ids;

    public DeliveryBreachRemedies(Supplier<String> ids) {
        this.ids = Objects.requireNonNull(ids, "ids");
    }

    /**
     * @param remainingSellerDeposit the seller deposit minus what the contract's earlier decisions took from it
     * @param settledMilestoneCount  milestones of the contract SETTLED before this decision
     */
    public RemedyDecision decide(BreachCase decided, Milestone milestone, ContractTermsSnapshot terms,
                                 VndAmount remainingSellerDeposit, int settledMilestoneCount, Instant now) {
        Objects.requireNonNull(now, "now");
        BreachReasonCode reason = decided.breachReasonCode();
        if (!decided.decidedOnRecord() || decided.status() != BreachCaseStatus.RESOLVED
                || decided.milestoneId() == null || !decided.milestoneId().equals(milestone.milestoneId())) {
            throw new IllegalStateException("Case " + decided.breachCaseId() + " is not a resolved #240 case of "
                    + milestone.milestoneId());
        }
        SignerRole atFault = decided.finalBreachingRole();
        List<RemedyLeg> legs = new ArrayList<>();
        VndAmount penalty = zero();
        VndAmount debt = zero();
        boolean refundAll = reason == BreachReasonCode.NON_DELIVERY
                || (reason == BreachReasonCode.FAILURE_TO_RECEIVE && atFault == SignerRole.SELLER);
        if (refundAll) {
            requireBatch(milestone);
            legs.add(leg(RemedyType.PAYMENT_REFUND, RemedyFundType.MILESTONE_PAYMENT, SignerRole.BUYER,
                    milestone.batchAmount()));
            if (atFault == SignerRole.SELLER) {
                penalty = RemedyCalculator.penalty(milestone, terms);
            }
        } else if (reason == BreachReasonCode.FAILURE_TO_RECEIVE && atFault == SignerRole.BUYER) {
            requireBatch(milestone);
            if (milestone.sellerWeighing() == null) {
                throw new IllegalStateException("Milestone " + milestone.milestoneId() + " was never weighed");
            }
            VndAmount declared = VndAmount.ofDong(milestone.sellerWeighing().declaredWeight()
                    .multiply(milestone.effectiveUnitPrice().value()));
            VndAmount seller = min(declared, milestone.batchAmount());
            VndAmount refund = new VndAmount(milestone.batchAmount().value().subtract(seller.value()));
            if (seller.value().signum() > 0) {
                legs.add(leg(RemedyType.PAYMENT_SETTLEMENT, RemedyFundType.MILESTONE_PAYMENT, SignerRole.SELLER,
                        seller));
            }
            if (refund.value().signum() > 0) {
                legs.add(leg(RemedyType.PAYMENT_REFUND, RemedyFundType.MILESTONE_PAYMENT, SignerRole.BUYER, refund));
            }
        } else if (reason == BreachReasonCode.SHORTFALL && atFault == SignerRole.SELLER) {
            penalty = shortfallPenalty(milestone, terms);
        }
        if (penalty.value().signum() > 0) {
            VndAmount forfeit = min(penalty, remainingSellerDeposit);
            debt = new VndAmount(penalty.value().subtract(forfeit.value()));
            if (forfeit.value().signum() > 0) {
                legs.add(leg(RemedyType.DEPOSIT_FORFEITURE, RemedyFundType.SELLER_DEPOSIT, SignerRole.BUYER, forfeit));
            }
        }
        if (atFault == null && legs.isEmpty()) {
            return null;
        }
        boolean pending = atFault != null && decided.contestStatus() != ContestStatus.CONTESTED;
        return new RemedyDecision(ids.get(), decided.contractId(), decided.breachCaseId(), milestone.milestoneId(),
                pending ? RemedyStatus.PENDING_CONTEST : RemedyStatus.FINALIZED, atFault,
                atFault == null ? null : reason, null, decided.decisionSource(), penalty, debt, settledMilestoneCount,
                legs, now, pending ? null : now);
    }

    /** True when the decision pays the milestone out, so finalizing it settles the milestone. */
    public static boolean settlesMilestone(RemedyDecision decision) {
        return decision.legs().stream().anyMatch(l -> l.fundType() == RemedyFundType.MILESTONE_PAYMENT);
    }

    /** sellerPenaltyRate x effectiveUnitPrice x (committedQuantity - sellerDeclaredWeight), never below 0. */
    static VndAmount shortfallPenalty(Milestone milestone, ContractTermsSnapshot terms) {
        if (milestone.sellerWeighing() == null || milestone.effectiveUnitPrice() == null) {
            throw new IllegalStateException("Milestone " + milestone.milestoneId() + " has no weighing or price");
        }
        BigDecimal missing = milestone.deliverableQuantity().subtract(milestone.sellerWeighing().declaredWeight());
        if (missing.signum() <= 0) {
            return zero();
        }
        BigDecimal rate = terms.negotiated().sellerPenaltyRate();
        BigDecimal cap = terms.negotiated().legalProfile().governingLaw().maxContractualPenaltyRate();
        if (rate.compareTo(cap) > 0) {
            throw new IllegalStateException("sellerPenaltyRate " + rate + " is above the legal cap " + cap);
        }
        return VndAmount.ofDong(rate.multiply(milestone.effectiveUnitPrice().value()).multiply(missing));
    }

    private static void requireBatch(Milestone milestone) {
        if (milestone.batchAmount() == null || milestone.effectiveUnitPrice() == null) {
            throw new IllegalStateException("Milestone " + milestone.milestoneId() + " has no locked batch");
        }
    }

    private RemedyLeg leg(RemedyType type, RemedyFundType fund, SignerRole payee, VndAmount amount) {
        return new RemedyLeg(ids.get(), type, fund, payee, amount);
    }

    private static VndAmount min(VndAmount a, VndAmount b) {
        return a.compareTo(b) <= 0 ? a : b;
    }

    private static VndAmount zero() {
        return new VndAmount(BigDecimal.ZERO);
    }
}
