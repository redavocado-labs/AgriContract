package com.agricontract.contract.domain.model.termination;

import com.agricontract.contract.domain.model.breach.BreachReasonCode;
import com.agricontract.contract.domain.model.breach.DecisionSource;
import com.agricontract.contract.domain.model.consent.SignerRole;
import com.agricontract.contract.domain.model.milestone.FundingStatus;
import com.agricontract.contract.domain.model.milestone.Milestone;
import com.agricontract.contract.domain.model.milestone.MilestoneStatus;
import com.agricontract.contract.domain.model.remedy.RemedyDecision;
import com.agricontract.contract.domain.model.remedy.RemedyFundType;
import com.agricontract.contract.domain.model.remedy.RemedyLeg;
import com.agricontract.contract.domain.model.remedy.RemedyStatus;
import com.agricontract.contract.domain.model.remedy.RemedyType;
import com.agricontract.contract.domain.model.terms.ContractTermsSnapshot;
import com.agricontract.contract.domain.model.terms.VndAmount;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.Objects;
import java.util.function.Supplier;

/**
 * The money of a termination (D105, milestone-escrow 6.3.3 and 6.5). Pure: no clock, no repository.
 *
 * <p>Escrow takes a MILESTONE_PAYMENT leg only from a decision on exactly one milestone, so a termination is
 * <ul>
 *   <li>one no-fault milestone decision per abandoned milestone whose batch is LOCKED (funded, not weighed): the whole
 *       batch back to the buyer, whoever is at fault;</li>
 *   <li>one contract-level decision for the deposits, the one the contract waits for (D93).</li>
 * </ul>
 * Mutual: both deposits (what is left of them) back to their owners, no penalty. For breach: the breaching party
 * forfeits what is left of its deposit to the other, the other deposit goes back; penaltyAmount = the breaching
 * party's rate x the value of the abandoned milestones; penaltyDebtAmount = what the forfeited deposit does not cover,
 * evidence only (no leg).
 */
public final class TerminationCalculator {
    private final Supplier<String> ids;

    public TerminationCalculator(Supplier<String> ids) {
        this.ids = Objects.requireNonNull(ids, "ids");
    }

    /** The decisions of a termination and why it happened. */
    public record Plan(RemedyDecision contractDecision, List<RemedyDecision> milestoneRefunds,
                       ContractTermination termination) {
        public Plan {
            milestoneRefunds = List.copyOf(milestoneRefunds);
        }
    }

    /** Deposits and forfeitures so far: what the deposits of the contract still hold. */
    public record Deposits(VndAmount buyerForfeited, VndAmount sellerForfeited) {
        public Deposits {
            Objects.requireNonNull(buyerForfeited, "buyerForfeited");
            Objects.requireNonNull(sellerForfeited, "sellerForfeited");
        }
    }

    public Plan mutual(String contractId, ContractTermsSnapshot terms, Deposits deposits, List<Milestone> milestones,
                       SignerRole confirmedBy, Instant now) {
        return mutual(contractId, terms, deposits, milestones, confirmedBy, now, Set.of());
    }

    public Plan mutual(String contractId, ContractTermsSnapshot terms, Deposits deposits, List<Milestone> milestones,
                       SignerRole confirmedBy, Instant now, Set<String> adjudicated) {
        return noFault(contractId, terms, deposits, milestones, confirmedBy, now, adjudicated,
                TerminationType.MUTUAL_TERMINATION);
    }

    /**
     * D128: the money of a contract superseded by its signed replacement, the same no-fault plan as a mutual
     * termination (deposits back, funded but not weighed batches back to the buyer, no penalty, no reputation).
     *
     * @param signedBy the party whose signature completed the replacement
     */
    public Plan replacement(String contractId, ContractTermsSnapshot terms, Deposits deposits,
                            List<Milestone> milestones, SignerRole signedBy, Instant now, Set<String> adjudicated) {
        return noFault(contractId, terms, deposits, milestones, signedBy, now, adjudicated,
                TerminationType.MUTUAL_REPLACEMENT);
    }

    private Plan noFault(String contractId, ContractTermsSnapshot terms, Deposits deposits, List<Milestone> milestones,
                         SignerRole confirmedBy, Instant now, Set<String> adjudicated, TerminationType type) {
        List<Milestone> abandoned = abandoned(milestones, adjudicated);
        List<RemedyDecision> refunds = refunds(contractId, abandoned, DecisionSource.MUTUAL,
                BreachReasonCode.MUTUAL_EXIT, now);
        VndAmount buyerLeft = left(terms.buyerDepositAmount(), deposits.buyerForfeited(), "buyer");
        VndAmount sellerLeft = left(terms.sellerDepositAmount(), deposits.sellerForfeited(), "seller");
        List<RemedyLeg> legs = new ArrayList<>();
        returnBuyerDeposit(legs, buyerLeft);
        returnSellerDeposit(legs, sellerLeft);
        RemedyDecision decision = new RemedyDecision(ids.get(), contractId, null, null, RemedyStatus.FINALIZED, null,
                BreachReasonCode.MUTUAL_EXIT, null, DecisionSource.MUTUAL, zero(), zero(), settled(milestones), legs,
                now, now, null);
        return new Plan(decision, refunds, new ContractTermination(decision.remedyDecisionId(), contractId,
                type, confirmedBy, null, null, ids(abandoned), now));
    }

    /**
     * @param basis        the FINALIZED fault decision the injured party terminates on
     * @param basisCaseId  its breach case, null when it has none
     */
    public Plan forBreach(String contractId, ContractTermsSnapshot terms, Deposits deposits,
                          List<Milestone> milestones, RemedyDecision basis, String basisCaseId,
                          SignerRole requestedBy, Instant now) {
        return forBreach(contractId, terms, deposits, milestones, basis, basisCaseId, requestedBy, now, Set.of());
    }

    public Plan forBreach(String contractId, ContractTermsSnapshot terms, Deposits deposits,
                          List<Milestone> milestones, RemedyDecision basis, String basisCaseId,
                          SignerRole requestedBy, Instant now, Set<String> adjudicated) {
        SignerRole breaching = Objects.requireNonNull(basis.finalBreachingRole(), "a basis decision has a fault");
        if (requestedBy == breaching) {
            throw new IllegalArgumentException("the breaching party never terminates for its own breach");
        }
        List<Milestone> abandoned = abandoned(milestones, adjudicated);
        List<RemedyDecision> refunds = refunds(contractId, abandoned, DecisionSource.SYSTEM, null, now);
        VndAmount buyerLeft = left(terms.buyerDepositAmount(), deposits.buyerForfeited(), "buyer");
        VndAmount sellerLeft = left(terms.sellerDepositAmount(), deposits.sellerForfeited(), "seller");
        VndAmount penalty = VndAmount.ofDong(rate(terms, breaching).multiply(value(abandoned, terms.negotiated().agreedPrice())));
        List<RemedyLeg> legs = new ArrayList<>();
        VndAmount forfeited;
        if (breaching == SignerRole.BUYER) {
            forfeited = buyerLeft;
            if (forfeited.value().signum() > 0) {
                legs.add(leg(RemedyType.DEPOSIT_FORFEITURE, RemedyFundType.BUYER_DEPOSIT, SignerRole.SELLER,
                        forfeited));
            }
            returnSellerDeposit(legs, sellerLeft);
        } else {
            forfeited = sellerLeft;
            if (forfeited.value().signum() > 0) {
                legs.add(leg(RemedyType.DEPOSIT_FORFEITURE, RemedyFundType.SELLER_DEPOSIT, SignerRole.BUYER,
                        forfeited));
            }
            returnBuyerDeposit(legs, buyerLeft);
        }
        BigDecimal debt = penalty.value().subtract(forfeited.value());
        VndAmount penaltyDebt = new VndAmount(debt.signum() > 0 ? debt : BigDecimal.ZERO.setScale(2));
        RemedyDecision decision = new RemedyDecision(ids.get(), contractId, null, null, RemedyStatus.FINALIZED,
                breaching, basis.breachReasonCode(), null, basis.decisionSource(), penalty, penaltyDebt,
                settled(milestones), legs, now, now, null);
        return new Plan(decision, refunds, new ContractTermination(decision.remedyDecisionId(), contractId,
                TerminationType.TERMINATION_FOR_BREACH, requestedBy, basis.attributionDecisionId(), basisCaseId,
                ids(abandoned), now));
    }

    private List<RemedyDecision> refunds(String contractId, List<Milestone> abandoned, DecisionSource source,
                                         BreachReasonCode reason, Instant now) {
        List<RemedyDecision> refunds = new ArrayList<>();
        for (Milestone m : abandoned) {
            if (m.fundingStatus() != FundingStatus.LOCKED) {
                continue;
            }
            if (m.status() != MilestoneStatus.IN_PROGRESS) {
                throw new IllegalStateException("Milestone " + m.milestoneId() + " is " + m.status()
                        + "; a terminated milestone is funded but not weighed (TerminationGuard)");
            }
            refunds.add(new RemedyDecision(ids.get(), contractId, null, m.milestoneId(), RemedyStatus.FINALIZED, null,
                    reason, null, source, zero(), zero(), 0,
                    List.of(leg(RemedyType.PAYMENT_REFUND, RemedyFundType.MILESTONE_PAYMENT, SignerRole.BUYER,
                            m.batchAmount())), now, now, null));
        }
        return refunds;
    }

    private static List<Milestone> abandoned(List<Milestone> milestones, Set<String> adjudicated) {
        return milestones.stream().filter(m -> m.status() != MilestoneStatus.SETTLED)
                .filter(m -> !adjudicated.contains(m.milestoneId())).toList();
    }

    private static List<String> ids(List<Milestone> milestones) {
        return milestones.stream().map(Milestone::milestoneId).toList();
    }

    private static int settled(List<Milestone> milestones) {
        return (int) milestones.stream().filter(m -> m.status() == MilestoneStatus.SETTLED).count();
    }

    /** The value of the abandoned obligations: the fixed batchAmount, else effectiveUnitPrice x committedQuantity. */
    private static BigDecimal value(List<Milestone> abandoned, VndAmount agreedPrice) {
        BigDecimal total = BigDecimal.ZERO;
        for (Milestone m : abandoned) {
            VndAmount price = m.effectiveUnitPrice() == null ? agreedPrice : m.effectiveUnitPrice();
            VndAmount batch = m.batchAmount() == null
                    ? VndAmount.ofDong(price.value().multiply(m.committedQuantity())) : m.batchAmount();
            total = total.add(batch.value());
        }
        return total;
    }

    /** The breaching party's signed penalty rate, already capped at signing (LTM 301); checked again here. */
    private static BigDecimal rate(ContractTermsSnapshot terms, SignerRole breaching) {
        BigDecimal rate = breaching == SignerRole.BUYER ? terms.negotiated().buyerPenaltyRate()
                : terms.negotiated().sellerPenaltyRate();
        BigDecimal cap = terms.negotiated().legalProfile().governingLaw().maxContractualPenaltyRate();
        if (rate.compareTo(cap) > 0) {
            throw new IllegalStateException(breaching + " penalty rate " + rate + " is above the legal cap " + cap);
        }
        return rate;
    }

    private void returnBuyerDeposit(List<RemedyLeg> legs, VndAmount left) {
        if (left.value().signum() > 0) {
            legs.add(leg(RemedyType.PAYMENT_REFUND, RemedyFundType.BUYER_DEPOSIT, SignerRole.BUYER, left));
        }
    }

    private void returnSellerDeposit(List<RemedyLeg> legs, VndAmount left) {
        if (left.value().signum() > 0) {
            legs.add(leg(RemedyType.PAYMENT_SETTLEMENT, RemedyFundType.SELLER_DEPOSIT, SignerRole.SELLER, left));
        }
    }

    private static VndAmount left(VndAmount deposit, VndAmount forfeited, String owner) {
        BigDecimal left = deposit.value().subtract(forfeited.value());
        if (left.signum() < 0) {
            throw new IllegalStateException("The " + owner + " deposit " + deposit.wire() + " lost more ("
                    + forfeited.wire() + ") than it held");
        }
        return new VndAmount(left);
    }

    private RemedyLeg leg(RemedyType type, RemedyFundType fund, SignerRole payee, VndAmount amount) {
        return new RemedyLeg(ids.get(), type, fund, payee, amount);
    }

    private static VndAmount zero() {
        return new VndAmount(BigDecimal.ZERO.setScale(2));
    }
}
