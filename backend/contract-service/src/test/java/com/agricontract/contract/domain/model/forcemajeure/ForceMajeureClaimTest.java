package com.agricontract.contract.domain.model.forcemajeure;

import com.agricontract.calendar.VietnamBusinessDays;
import com.agricontract.contract.domain.exception.ContractConflictException;
import com.agricontract.contract.domain.model.breach.BreachCase;
import com.agricontract.contract.domain.model.breach.BreachCaseStatus;
import com.agricontract.contract.domain.model.breach.ContestStatus;
import com.agricontract.contract.domain.model.consent.SignerRole;
import com.agricontract.contract.domain.model.milestone.FundingStatus;
import com.agricontract.contract.domain.model.milestone.Milestone;
import com.agricontract.contract.domain.model.milestone.MilestoneStatus;
import com.agricontract.contract.domain.model.milestone.SettlementPath;
import com.agricontract.contract.domain.model.terms.VndAmount;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** D127 (#244): the claim, its limits, the decision on its BreachCase and what the milestone does. */
class ForceMajeureClaimTest {
    private static final VietnamBusinessDays CALENDAR = new VietnamBusinessDays(Set.of());
    // Monday 2026-11-30, 10:00 ICT.
    private static final Instant NOW = Instant.parse("2026-11-30T03:00:00Z");
    private static final BigDecimal COMMITTED = new BigDecimal("1000");

    @Test
    void aClaimInsideTheWindow_isOnTime_andIgnoresTheLateReason() {
        ForceMajeureClaim claim = file(LocalDate.parse("2026-11-26"), BigDecimal.ZERO, "ignored", 3);
        assertThat(claim.reportDeadline()).as("Thu + 3 business days = Tue").isEqualTo(LocalDate.parse("2026-12-01"));
        assertThat(claim.late()).isFalse();
        assertThat(claim.lateReason()).isNull();
    }

    @Test
    void aLateClaim_needsAReason() {
        LocalDate known = LocalDate.parse("2026-11-20");
        assertThatThrownBy(() -> file(known, BigDecimal.ZERO, null, 3)).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("lateReason");
        assertThatThrownBy(() -> file(known, BigDecimal.ZERO, "  ", 3)).isInstanceOf(IllegalArgumentException.class);
        ForceMajeureClaim late = file(known, BigDecimal.ZERO, " no signal after the storm ", 3);
        assertThat(late.late()).isTrue();
        assertThat(late.lateReason()).isEqualTo("no signal after the storm");
    }

    @Test
    void theStatementIsChecked() {
        assertThatThrownBy(() -> file(LocalDate.parse("2026-12-01"), BigDecimal.ZERO, null, 3))
                .hasMessageContaining("future");
        assertThatThrownBy(() -> file(LocalDate.parse("2026-11-30"), new BigDecimal("1000.001"), null, 3))
                .hasMessageContaining("remainingQuantityKg");
        assertThatThrownBy(() -> file(LocalDate.parse("2026-11-30"), new BigDecimal("-1"), null, 3))
                .hasMessageContaining("remainingQuantityKg");
        assertThatThrownBy(() -> file(LocalDate.parse("2026-11-30"), new BigDecimal("1.0001"), null, 3))
                .hasMessageContaining("three decimals");
    }

    @Test
    void claimsLeft_twoThenOneAfterAFinalRejection_neverMoreThanTwo() {
        assertThat(ForceMajeureClaim.claimsLeft(List.of())).isEqualTo(2);
        ForceMajeureClaim first = file(LocalDate.parse("2026-11-30"), BigDecimal.ZERO, null, 3);
        assertThat(ForceMajeureClaim.claimsLeft(List.of(first))).as("under review").isZero();
        ForceMajeureClaim rejected = first.decided(ForceMajeureDecision.REJECTED);
        assertThat(ForceMajeureClaim.claimsLeft(List.of(rejected))).as("not final yet").isZero();
        assertThat(ForceMajeureClaim.claimsLeft(List.of(rejected.finalized(NOW)))).isEqualTo(1);
        ForceMajeureClaim approved = first.decided(ForceMajeureDecision.APPROVED).finalized(NOW);
        assertThat(ForceMajeureClaim.claimsLeft(List.of(approved))).isZero();
        ForceMajeureClaim second = new ForceMajeureClaim("fm-2", "c-1", "m-1", 1, 2, first.eventKnownOn(),
                first.reportDeadline(), false, null, BigDecimal.ZERO, COMMITTED, MilestoneStatus.IN_PROGRESS, null,
                NOW, ForceMajeureDecision.REJECTED, NOW, NOW);
        assertThat(ForceMajeureClaim.claimsLeft(List.of(rejected.finalized(NOW), second))).isZero();
    }

    @Test
    void theContesterIsThePartyTheDecisionGoesAgainst() {
        assertThat(ForceMajeureDecision.APPROVED.contester()).isEqualTo(SignerRole.BUYER);
        assertThat(ForceMajeureDecision.REJECTED.contester()).isEqualTo(SignerRole.SELLER);
    }

    @Test
    void theCaseIsDecidedWithNoFault_contestedOnce_andDecidedAgainByAnotherArbitrator() {
        BreachCase claimed = BreachCase.claimedForceMajeure("fm-1", "c-1", "m-1", List.of("f-1"), NOW);
        assertThat(claimed.allegedBreachingRole()).isNull();
        assertThat(claimed.undecided()).isTrue();
        Instant window = NOW.plusSeconds(172_800);
        BreachCase decided = claimed.decideForceMajeure(List.of("forceMajeureDecision=REJECTED"), NOW, "arb-1", window);
        assertThat(decided.status()).isEqualTo(BreachCaseStatus.RESOLVED);
        assertThat(decided.finalBreachingRole()).isNull();
        assertThat(decided.contestStatus()).isEqualTo(ContestStatus.OPEN);
        assertThat(decided.undecided()).as("the window is open").isTrue();
        assertThatThrownBy(() -> decided.resolve(null,
                com.agricontract.contract.domain.model.breach.DecisionSource.ARBITRATOR, List.of(), false, NOW,
                "arb-1", window)).isInstanceOf(ContractConflictException.class);

        BreachCase contested = decided.contestForceMajeure("the commune confirms it", List.of(), NOW, "seller-1");
        assertThat(contested.status()).isEqualTo(BreachCaseStatus.UNDER_REVIEW);
        assertThat(contested.contestStatus()).isEqualTo(ContestStatus.CONTESTED);
        assertThatThrownBy(() -> contested.decideForceMajeure(List.of(), NOW, "arb-1", window))
                .isInstanceOf(ContractConflictException.class).hasMessageContaining("another ARBITRATOR");
        BreachCase again = contested.decideForceMajeure(List.of(), NOW, "arb-2", window);
        assertThat(again.contestStatus()).isEqualTo(ContestStatus.CONTESTED);
        assertThat(again.undecided()).as("final").isFalse();
    }

    @Test
    void aHeldCaseIsSuperseded_orItsWindowReopens() {
        BreachCase held = BreachCase.decidedBySystem("b-1", "c-1", "m-1",
                com.agricontract.contract.domain.model.breach.BreachRequester.BUYER, SignerRole.SELLER,
                com.agricontract.contract.domain.model.breach.BreachReasonCode.NON_DELIVERY,
                com.agricontract.contract.domain.model.breach.BreachSeverity.MATERIAL, List.of(), List.of(), NOW,
                NOW.plusSeconds(60));
        BreachCase superseded = held.supersedeByForceMajeure("fm-1", NOW, "arb-1");
        assertThat(superseded.finalBreachingRole()).isNull();
        assertThat(superseded.contestStatus()).isEqualTo(ContestStatus.NOT_APPLICABLE);
        assertThat(superseded.undecided()).isFalse();
        Instant later = NOW.plusSeconds(999_999);
        assertThat(held.reopenContestWindow(later).contestDeadline()).isEqualTo(later);
    }

    @Test
    void theMilestoneWaits_thenResumesWithTheReviewTimeAdded_orEndsWithTheBatchBackToTheBuyer() {
        Milestone created = milestone(MilestoneStatus.CREATED, FundingStatus.NOT_REQUESTED);
        assertThat(created.claimForceMajeure()).isEqualTo(MilestoneStatus.CREATED);
        assertThat(created.status()).isEqualTo(MilestoneStatus.FORCE_MAJEURE_PENDING_REVIEW);
        created.resumeAfterForceMajeure(MilestoneStatus.CREATED, 2, new BigDecimal("400"));
        assertThat(created.status()).isEqualTo(MilestoneStatus.CREATED);
        assertThat(created.forceMajeureDelayBusinessDays()).isEqualTo(2);
        assertThat(created.deliverableQuantity()).isEqualByComparingTo("400");
        assertThat(created.committedQuantity()).isEqualByComparingTo("1000");

        Milestone lockedMeanwhile = milestone(MilestoneStatus.FORCE_MAJEURE_PENDING_REVIEW, FundingStatus.LOCKED);
        lockedMeanwhile.resumeAfterForceMajeure(MilestoneStatus.CREATED, 0, null);
        assertThat(lockedMeanwhile.status()).as("got its lock during the review").isEqualTo(MilestoneStatus.IN_PROGRESS);

        Milestone lost = milestone(MilestoneStatus.FORCE_MAJEURE_PENDING_REVIEW, FundingStatus.LOCKED);
        var settlement = lost.settleByForceMajeure(NOW);
        assertThat(lost.status()).isEqualTo(MilestoneStatus.SETTLED);
        assertThat(settlement.path()).isEqualTo(SettlementPath.FORCE_MAJEURE);
        assertThat(settlement.sellerAmount().wire()).isEqualTo("0.00");
        assertThat(settlement.buyerRefundAmount().wire()).isEqualTo("95000000.00");
        assertThat(lost.isFundingDue(LocalDate.parse("2030-01-01"))).isFalse();

        Milestone inFlight = milestone(MilestoneStatus.FORCE_MAJEURE_PENDING_REVIEW, FundingStatus.FUNDING_PENDING);
        assertThatThrownBy(() -> inFlight.settleByForceMajeure(NOW)).hasMessageContaining("in flight");

        Milestone received = milestone(MilestoneStatus.BUYER_RECEIVED, FundingStatus.LOCKED);
        assertThatThrownBy(received::claimForceMajeure).isInstanceOf(ContractConflictException.class);
    }

    @Test
    void theReviewTimeIsRoundedUpToTheBusinessDaysTouched() {
        // Monday 10:00 to Tuesday 09:00 ICT touches Monday and Tuesday.
        assertThat(Milestone.businessDaysTouched(NOW, NOW.plusSeconds(23 * 3600), CALENDAR)).isEqualTo(2);
        assertThat(Milestone.businessDaysTouched(NOW, NOW.plusSeconds(3600), CALENDAR)).isEqualTo(1);
    }

    private static ForceMajeureClaim file(LocalDate known, BigDecimal remaining, String lateReason, int window) {
        return ForceMajeureClaim.file("fm-1", "c-1", "m-1", 1, 1, known, remaining, lateReason, COMMITTED,
                MilestoneStatus.IN_PROGRESS, null, window, NOW, CALENDAR);
    }

    private static Milestone milestone(MilestoneStatus status, FundingStatus funding) {
        boolean priced = funding != FundingStatus.NOT_REQUESTED;
        return Milestone.reconstitute("m-1", "c-1", 1, COMMITTED, LocalDate.parse("2026-12-20"), 2,
                LocalDate.parse("2026-12-10"), status, funding, priced ? VndAmount.parse("95000.00") : null,
                priced ? VndAmount.parse("95000000.00") : null, priced ? NOW : null,
                funding == FundingStatus.LOCKED ? NOW : null, 0, null, null, null, null);
    }
}
