package com.agricontract.contract.application.service;

import com.agricontract.calendar.VietnamBusinessDays;
import com.agricontract.contract.application.dto.MilestoneGuideViews.Action;
import com.agricontract.contract.application.dto.MilestoneGuideViews.NextStep;
import com.agricontract.contract.application.dto.MilestoneGuideViews.StepType;
import com.agricontract.contract.application.dto.MilestoneGuideViews.WaitingOn;
import com.agricontract.contract.domain.model.consent.SignerRole;
import com.agricontract.contract.domain.model.milestone.BuyerReceipt;
import com.agricontract.contract.domain.model.milestone.FundingCure;
import com.agricontract.contract.domain.model.milestone.FundingStatus;
import com.agricontract.contract.domain.model.milestone.Milestone;
import com.agricontract.contract.domain.model.milestone.MilestoneStatus;
import com.agricontract.contract.domain.model.milestone.SellerWeighing;
import com.agricontract.contract.domain.model.terms.VndAmount;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** The states the integration tests do not reach: funding, windows that passed, a contract that is ending. */
class MilestoneGuideTest {
    private static final Instant NOW = Instant.parse("2036-12-10T03:00:00Z");
    private static final Instant LATER = NOW.plusSeconds(3600);
    private static final LocalDate DELIVERY = LocalDate.parse("2036-12-17");

    private boolean active = true;
    private boolean terminating;
    private FundingCure cure;
    private Instant confirmClosesAt = LATER;

    @Test
    void anUnfundedMilestone_waitsForWhoeverCanMoveTheMoney() {
        assertThat(step(FundingStatus.NOT_REQUESTED)).as("from the funding date, in Vietnam").isEqualTo(
                new NextStep(WaitingOn.BUYER, StepType.FUNDING, Instant.parse("2036-12-03T17:00:00Z")));
        assertThat(step(FundingStatus.FUNDING_PENDING)).isEqualTo(
                new NextStep(WaitingOn.SYSTEM, StepType.FUNDING, null));
        assertThat(step(FundingStatus.FUNDING_FAILED)).as("no cure window: an operator retries").isEqualTo(
                new NextStep(WaitingOn.OPERATOR, StepType.FUNDING, null));
        cure = new FundingCure(LATER, null, null);
        assertThat(step(FundingStatus.FUNDING_FAILED)).isEqualTo(
                new NextStep(WaitingOn.BUYER, StepType.CURE_FUNDING, LATER));
        cure = new FundingCure(LATER, NOW, null);
        assertThat(step(FundingStatus.FUNDING_FAILED)).isEqualTo(
                new NextStep(WaitingOn.SYSTEM, StepType.CURE_FUNDING, null));
    }

    @Test
    void aFundedMilestone_isWeighedByTheEndOfItsDeadlineDay() {
        assertThat(MilestoneGuide.nextStep(facts(milestone(MilestoneStatus.IN_PROGRESS, FundingStatus.LOCKED),
                SignerRole.SELLER))).isEqualTo(new NextStep(WaitingOn.SELLER, StepType.WEIGH,
                DELIVERY.plusDays(1).atStartOfDay(VietnamBusinessDays.ICT).toInstant().minusMillis(1)));
    }

    @Test
    void anEndingOrEndedContract_offersNothing() {
        Milestone m = milestone(MilestoneStatus.BUYER_RECEIVED, FundingStatus.LOCKED);
        terminating = true;
        assertThat(MilestoneGuide.actions(facts(m, SignerRole.BUYER))).isEmpty();
        assertThat(MilestoneGuide.outcomes(facts(m, SignerRole.BUYER))).isEmpty();
        assertThat(MilestoneGuide.nextStep(facts(m, SignerRole.BUYER)))
                .isEqualTo(new NextStep(WaitingOn.SYSTEM, StepType.REFUND, null));
        terminating = false;
        active = false;
        assertThat(MilestoneGuide.actions(facts(m, SignerRole.BUYER))).isEmpty();
        assertThat(MilestoneGuide.nextStep(facts(m, SignerRole.BUYER))).isNull();
    }

    @Test
    void afterTheConfirmWindow_theFlagIsGone_andTheConfirmStays() {
        Milestone m = milestone(MilestoneStatus.BUYER_RECEIVED, FundingStatus.LOCKED);
        confirmClosesAt = NOW;
        assertThat(MilestoneGuide.actions(facts(m, SignerRole.BUYER)))
                .containsExactly(Action.CONFIRM, Action.REPORT_BREACH);
    }

    @Test
    void aViewerWhoIsNoParty_getsTheNextStepOnly() {
        Milestone m = milestone(MilestoneStatus.BUYER_RECEIVED, FundingStatus.LOCKED);
        assertThat(MilestoneGuide.actions(facts(m, null))).isEmpty();
        assertThat(MilestoneGuide.outcomes(facts(m, null))).isEmpty();
        assertThat(MilestoneGuide.nextStep(facts(m, null)).type()).isEqualTo(StepType.CONFIRM_OR_FLAG);
    }

    private NextStep step(FundingStatus funding) {
        return MilestoneGuide.nextStep(facts(milestone(MilestoneStatus.CREATED, funding), SignerRole.BUYER));
    }

    private MilestoneGuide.Facts facts(Milestone milestone, SignerRole role) {
        return new MilestoneGuide.Facts(active, terminating, milestone, role, "u-1", NOW, DELIVERY, cure,
                Duration.ofHours(1), LATER, confirmClosesAt, null, new BigDecimal("0.005"), false, null, false, null,
                null, List.of(), List.of(), null);
    }

    private static Milestone milestone(MilestoneStatus status, FundingStatus funding) {
        boolean received = status == MilestoneStatus.BUYER_RECEIVED;
        return Milestone.reconstitute("m-1", "c-1", 1, new BigDecimal("10000"), LocalDate.parse("2036-12-15"), 2,
                LocalDate.parse("2036-12-04"), status, funding, VndAmount.parse("50000.00"),
                VndAmount.parse("500000000.00"), NOW, NOW, 0, null,
                received ? new SellerWeighing(new BigDecimal("10000"), "f-1", null, NOW, 1) : null,
                received ? new BuyerReceipt(new BigDecimal("9000"), "f-2", null, NOW) : null, null, null);
    }
}
