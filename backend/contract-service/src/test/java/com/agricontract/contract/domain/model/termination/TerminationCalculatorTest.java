package com.agricontract.contract.domain.model.termination;

import static com.agricontract.contract.domain.model.terms.CoffeeTermsFixtures.goods;
import static com.agricontract.contract.domain.model.terms.CoffeeTermsFixtures.input;
import static com.agricontract.contract.domain.model.terms.CoffeeTermsFixtures.template;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.groups.Tuple.tuple;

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
import com.agricontract.contract.domain.model.terms.ContractTermsInput;
import com.agricontract.contract.domain.model.terms.ContractTermsSnapshot;
import com.agricontract.contract.domain.model.terms.MilestoneTerm;
import com.agricontract.contract.domain.model.terms.VndAmount;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * D105 money table on the worked example: 4 milestones of 10,000 kg at 100,000 = 1,000,000,000 each, total
 * 4,000,000,000; buyer deposit 5% = 200,000,000; both penalty rates 8%. Milestone 1 SETTLED, milestone 2 funded but
 * not weighed (1,000,000,000 locked), milestones 3 and 4 not funded yet: 3,000,000,000 abandoned.
 */
class TerminationCalculatorTest {
    private static final Instant NOW = Instant.parse("2026-11-30T03:00:00Z");
    private static final String CONTRACT = UUID.randomUUID().toString();
    private static final String M1 = UUID.randomUUID().toString();
    private static final String M2 = UUID.randomUUID().toString();
    private static final String M3 = UUID.randomUUID().toString();
    private static final String M4 = UUID.randomUUID().toString();
    private static final String BASIS_CASE = UUID.randomUUID().toString();

    private final TerminationCalculator calculator = new TerminationCalculator(() -> UUID.randomUUID().toString());

    @Test
    void mutual_returnsTheDepositsAndTheFundedBatch_withNoPenalty() {
        TerminationCalculator.Plan plan = calculator.mutual(CONTRACT, terms("0.00"), nothingForfeited(), example(),
                SignerRole.SELLER, NOW);

        assertThat(plan.milestoneRefunds()).singleElement().satisfies(refund -> {
            assertThat(refund.milestoneId()).isEqualTo(M2);
            assertThat(refund.breachCaseId()).isNull();
            assertThat(refund.finalBreachingRole()).isNull();
            assertThat(refund.decisionSource()).isEqualTo(DecisionSource.MUTUAL);
            assertThat(refund.status()).isEqualTo(RemedyStatus.FINALIZED);
            assertThat(refund.legs()).extracting(RemedyLeg::remedyType, RemedyLeg::fundType, RemedyLeg::role,
                    l -> l.amount().wire()).containsExactly(tuple(RemedyType.PAYMENT_REFUND,
                    RemedyFundType.MILESTONE_PAYMENT, SignerRole.BUYER, "1000000000.00"));
        });
        RemedyDecision decision = plan.contractDecision();
        assertThat(decision.contractLevel()).isTrue();
        assertThat(decision.finalBreachingRole()).isNull();
        assertThat(decision.penaltyEligible()).isFalse();
        assertThat(decision.breachReasonCode()).isEqualTo(BreachReasonCode.MUTUAL_EXIT);
        assertThat(decision.decisionSource()).isEqualTo(DecisionSource.MUTUAL);
        assertThat(decision.penaltyAmount().wire()).isEqualTo("0.00");
        assertThat(decision.settledMilestoneCount()).isEqualTo(1);
        assertThat(decision.legs()).extracting(RemedyLeg::remedyType, RemedyLeg::fundType, RemedyLeg::role,
                l -> l.amount().wire()).containsExactly(tuple(RemedyType.PAYMENT_REFUND,
                RemedyFundType.BUYER_DEPOSIT, SignerRole.BUYER, "200000000.00"));
        assertThat(plan.termination().terminationType()).isEqualTo(TerminationType.MUTUAL_TERMINATION);
        assertThat(plan.termination().requestedBy()).isEqualTo(SignerRole.SELLER);
        assertThat(plan.termination().attributionDecisionId()).isNull();
        assertThat(plan.termination().affectedMilestoneIds()).containsExactly(M2, M3, M4);
        assertThat(plan.termination().remedyDecisionId()).isEqualTo(decision.remedyDecisionId());
    }

    @Test
    void mutual_returnsASellerDepositToTheSellerToo() {
        TerminationCalculator.Plan plan = calculator.mutual(CONTRACT, terms("0.03"), nothingForfeited(), example(),
                SignerRole.BUYER, NOW);

        assertThat(plan.contractDecision().legs()).extracting(RemedyLeg::remedyType, RemedyLeg::fundType,
                RemedyLeg::role, l -> l.amount().wire()).containsExactly(
                tuple(RemedyType.PAYMENT_REFUND, RemedyFundType.BUYER_DEPOSIT, SignerRole.BUYER, "200000000.00"),
                tuple(RemedyType.PAYMENT_SETTLEMENT, RemedyFundType.SELLER_DEPOSIT, SignerRole.SELLER,
                        "120000000.00"));
    }

    @Test
    void sellerAtFault_noSellerDeposit_wholePenaltyIsUncollected_andTheBuyerGetsEverythingBack() {
        TerminationCalculator.Plan plan = calculator.forBreach(CONTRACT, terms("0.00"), nothingForfeited(),
                example(), basis(SignerRole.SELLER), BASIS_CASE, SignerRole.BUYER, NOW);

        RemedyDecision decision = plan.contractDecision();
        assertThat(decision.finalBreachingRole()).isEqualTo(SignerRole.SELLER);
        assertThat(decision.breachReasonCode()).isEqualTo(BreachReasonCode.QUALITY_BELOW_COMMITTED);
        assertThat(decision.decisionSource()).isEqualTo(DecisionSource.INSPECTOR_L1_5);
        assertThat(decision.reputationEligible()).isTrue();
        assertThat(decision.penaltyAmount().wire()).as("8% x 3,000,000,000").isEqualTo("240000000.00");
        assertThat(decision.penaltyDebtAmount().wire()).isEqualTo("240000000.00");
        assertThat(decision.legs()).extracting(RemedyLeg::remedyType, RemedyLeg::fundType, RemedyLeg::role,
                l -> l.amount().wire()).containsExactly(tuple(RemedyType.PAYMENT_REFUND,
                RemedyFundType.BUYER_DEPOSIT, SignerRole.BUYER, "200000000.00"));
        assertThat(plan.milestoneRefunds()).singleElement().satisfies(refund -> {
            assertThat(refund.finalBreachingRole()).as("the batch refund carries no fault").isNull();
            assertThat(refund.buyerRefund().wire()).isEqualTo("1000000000.00");
        });
        assertThat(plan.termination().terminationType()).isEqualTo(TerminationType.TERMINATION_FOR_BREACH);
        assertThat(plan.termination().attributionDecisionId()).isEqualTo(BASIS_CASE);
        assertThat(plan.termination().breachCaseId()).isEqualTo(BASIS_CASE);
        assertThat(plan.termination().requestedBy()).isEqualTo(SignerRole.BUYER);
    }

    @Test
    void buyerAtFault_forfeitsItsDeposit_theFundedBatchStillGoesBack_andTheRestIsUncollected() {
        TerminationCalculator.Plan plan = calculator.forBreach(CONTRACT, terms("0.00"), nothingForfeited(),
                example(), basis(SignerRole.BUYER), null, SignerRole.SELLER, NOW);

        RemedyDecision decision = plan.contractDecision();
        assertThat(decision.legs()).extracting(RemedyLeg::remedyType, RemedyLeg::fundType, RemedyLeg::role,
                l -> l.amount().wire()).containsExactly(tuple(RemedyType.DEPOSIT_FORFEITURE,
                RemedyFundType.BUYER_DEPOSIT, SignerRole.SELLER, "200000000.00"));
        assertThat(decision.penaltyAmount().wire()).isEqualTo("240000000.00");
        assertThat(decision.penaltyDebtAmount().wire()).as("240,000,000 - 200,000,000").isEqualTo("40000000.00");
        assertThat(plan.milestoneRefunds()).singleElement().satisfies(refund ->
                assertThat(refund.buyerRefund().wire()).as("payment money is never used for a penalty")
                        .isEqualTo("1000000000.00"));
        assertThat(plan.termination().breachCaseId()).isNull();
    }

    @Test
    void anEarlierForfeiture_leavesLessToForfeit_andMoreUncollected() {
        TerminationCalculator.Plan plan = calculator.forBreach(CONTRACT, terms("0.00"),
                new TerminationCalculator.Deposits(VndAmount.parse("50000000.00"), VndAmount.parse("0.00")),
                example(), basis(SignerRole.BUYER), null, SignerRole.SELLER, NOW);

        assertThat(plan.contractDecision().legs()).extracting(RemedyLeg::remedyType, RemedyLeg::fundType,
                RemedyLeg::role, l -> l.amount().wire()).containsExactly(
                tuple(RemedyType.DEPOSIT_FORFEITURE, RemedyFundType.BUYER_DEPOSIT, SignerRole.SELLER,
                        "150000000.00"));
        assertThat(plan.contractDecision().penaltyDebtAmount().wire()).isEqualTo("90000000.00");
    }

    @Test
    void aSellerDepositAboveThePenalty_isForfeitedWhole_andNothingIsLeftUncollected() {
        TerminationCalculator.Plan plan = calculator.forBreach(CONTRACT, terms("0.10"), nothingForfeited(),
                example(), basis(SignerRole.SELLER), BASIS_CASE, SignerRole.BUYER, NOW);

        assertThat(plan.contractDecision().legs()).extracting(RemedyLeg::remedyType, RemedyLeg::fundType,
                RemedyLeg::role, l -> l.amount().wire()).containsExactly(
                tuple(RemedyType.DEPOSIT_FORFEITURE, RemedyFundType.SELLER_DEPOSIT, SignerRole.BUYER,
                        "400000000.00"),
                tuple(RemedyType.PAYMENT_REFUND, RemedyFundType.BUYER_DEPOSIT, SignerRole.BUYER, "200000000.00"));
        assertThat(plan.contractDecision().penaltyDebtAmount().wire()).isEqualTo("0.00");
    }

    @Test
    void theBreachingParty_neverTerminatesForItsOwnBreach() {
        assertThatThrownBy(() -> calculator.forBreach(CONTRACT, terms("0.00"), nothingForfeited(), example(),
                basis(SignerRole.SELLER), BASIS_CASE, SignerRole.SELLER, NOW))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aFundedBatchAlreadyWeighed_isABrokenGuard_notARefund() {
        List<Milestone> weighed = List.of(milestone(M1, 1, MilestoneStatus.SETTLED, FundingStatus.LOCKED),
                milestone(M2, 2, MilestoneStatus.SELLER_WEIGHED, FundingStatus.LOCKED));

        assertThatThrownBy(() -> calculator.mutual(CONTRACT, terms("0.00"), nothingForfeited(), weighed,
                SignerRole.BUYER, NOW)).isInstanceOf(IllegalStateException.class);
    }

    private static TerminationCalculator.Deposits nothingForfeited() {
        return new TerminationCalculator.Deposits(VndAmount.parse("0.00"), VndAmount.parse("0.00"));
    }

    /** The final fault decision terminated on: its attribution id is its breach case. */
    private static RemedyDecision basis(SignerRole breaching) {
        return new RemedyDecision(UUID.randomUUID().toString(), CONTRACT, BASIS_CASE, M1, RemedyStatus.FINALIZED,
                breaching, BreachReasonCode.QUALITY_BELOW_COMMITTED, null, DecisionSource.INSPECTOR_L1_5,
                VndAmount.parse("0.00"), VndAmount.parse("0.00"), 0, List.of(), NOW, NOW);
    }

    static List<Milestone> example() {
        return List.of(milestone(M1, 1, MilestoneStatus.SETTLED, FundingStatus.LOCKED),
                milestone(M2, 2, MilestoneStatus.IN_PROGRESS, FundingStatus.LOCKED),
                milestone(M3, 3, MilestoneStatus.CREATED, FundingStatus.NOT_REQUESTED),
                milestone(M4, 4, MilestoneStatus.CREATED, FundingStatus.NOT_REQUESTED));
    }

    static Milestone milestone(String id, int index, MilestoneStatus status, FundingStatus funding) {
        LocalDate date = LocalDate.of(2036, 12, 15).plusMonths(index);
        boolean fixed = funding != FundingStatus.NOT_REQUESTED;
        return Milestone.reconstitute(id, CONTRACT, index, new BigDecimal("10000"), date, 2, date.minusDays(10),
                status, funding, VndAmount.parse("100000.00"),
                fixed ? VndAmount.parse("1000000000.00") : null, fixed ? NOW : null,
                funding == FundingStatus.LOCKED ? NOW : null, 0, null, null, null, null);
    }

    /** 4 x 10,000 kg at 100,000; buyer deposit 5%, the given seller deposit rate, both penalty rates 8%. */
    private static ContractTermsSnapshot terms(String sellerDepositRate) {
        ContractTermsInput b = input();
        List<MilestoneTerm> schedule = List.of(1, 2, 3, 4).stream()
                .map(i -> new MilestoneTerm(i, new BigDecimal("10000"), LocalDate.of(2036, 12, 15).plusMonths(i), 2))
                .toList();
        ContractTermsInput negotiated = new ContractTermsInput(VndAmount.parse("100000.00"), b.currency(), schedule,
                b.qualityTerms(), b.deliveryTerms(), b.inspectionTerms(), b.priceBand(), b.priceAdjustmentRule(),
                b.toleranceRate(), b.shortfallPenaltyThreshold(), new BigDecimal("0.08"), new BigDecimal("0.08"),
                b.forceMajeureReportWindowDays(), b.buyerConfirmWindowDays(), new BigDecimal("0.05"),
                b.disputeFloorReleaseRate(), new BigDecimal(sellerDepositRate), b.level2InspectorOrg(),
                b.legalProfile(), b.fundingLeadBusinessDays());
        return new ContractTermsSnapshot(negotiated, template(), goods(), VndAmount.parse("4000000000.00"));
    }
}
