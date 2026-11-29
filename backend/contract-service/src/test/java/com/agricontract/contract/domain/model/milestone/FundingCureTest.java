package com.agricontract.contract.domain.model.milestone;

import com.agricontract.calendar.VietnamBusinessDays;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class FundingCureTest {
    private static final Instant DEADLINE = Instant.parse("2026-12-03T16:59:59.999Z");
    private static final Instant NOW = Instant.parse("2026-12-01T03:00:00Z");

    @Test
    void aRunningWindow_showsItsDeadline_untilTheBatchIsLocked() {
        FundingCure cure = new FundingCure(DEADLINE, null, null);

        assertThat(cure.status()).isEqualTo(FundingCureStatus.RUNNING);
        assertThat(cure.shownDeadline()).isEqualTo(DEADLINE);
        assertThat(cure.shownFor(FundingStatus.FUNDING_FAILED)).isTrue();
        assertThat(cure.shownFor(FundingStatus.FUNDING_PENDING)).as("an operator retry is still inside the window")
                .isTrue();
        assertThat(cure.shownFor(FundingStatus.LOCKED)).as("cured in time").isFalse();
    }

    @Test
    void aPausedWindow_hidesTheDeadline_becauseTheClockIsStopped() {
        FundingCure cure = new FundingCure(DEADLINE, NOW, null);

        assertThat(cure.status()).isEqualTo(FundingCureStatus.PAUSED);
        assertThat(cure.shownDeadline()).isNull();
    }

    @Test
    void aDecidedWindow_staysOnRecord_evenAfterALateLock() {
        FundingCure cure = new FundingCure(DEADLINE, null, null).decided(DEADLINE.plusSeconds(60));

        assertThat(cure.status()).isEqualTo(FundingCureStatus.BREACH_DECIDED);
        assertThat(cure.shownDeadline()).isEqualTo(DEADLINE);
        assertThat(cure.shownFor(FundingStatus.LOCKED)).isTrue();
    }

    private static final VietnamBusinessDays CALENDAR = new VietnamBusinessDays(java.util.Set.of());

    @Test
    void aShortOutageOnABusinessDay_givesBackAWholeDay() {
        // Monday 2026-11-30 10:00 to 15:00 ICT, deadline Thursday 2026-12-03 23:59:59.999 ICT.
        FundingCure paused = new FundingCure(DEADLINE, Instant.parse("2026-11-30T03:00:00Z"), null);

        FundingCure resumed = paused.accountForFailure(FundingCure.INSUFFICIENT_BALANCE,
                Instant.parse("2026-11-30T08:00:00Z"), CALENDAR);

        assertThat(resumed.pausedAt()).isNull();
        assertThat(resumed.deadline()).as("Friday 23:59:59.999 ICT")
                .isEqualTo(Instant.parse("2026-12-04T16:59:59.999Z"));
    }

    @Test
    void anOutageOverTwoBusinessDays_givesBackBoth() {
        // Monday 10:00 to Tuesday 15:00 ICT.
        FundingCure paused = new FundingCure(DEADLINE, Instant.parse("2026-11-30T03:00:00Z"), null);

        FundingCure resumed = paused.accountForFailure(FundingCure.INSUFFICIENT_BALANCE,
                Instant.parse("2026-12-01T08:00:00Z"), CALENDAR);

        assertThat(resumed.deadline()).as("over the weekend to Monday 23:59:59.999 ICT")
                .isEqualTo(Instant.parse("2026-12-07T16:59:59.999Z"));
    }

    @Test
    void anOutageWhollyOnAWeekend_givesNothingBack() {
        // Saturday 2026-11-28 10:00 to Sunday 15:00 ICT.
        FundingCure paused = new FundingCure(DEADLINE, Instant.parse("2026-11-28T03:00:00Z"), null);

        FundingCure resumed = paused.accountForFailure(FundingCure.INSUFFICIENT_BALANCE,
                Instant.parse("2026-11-29T08:00:00Z"), CALENDAR);

        assertThat(resumed.deadline()).isEqualTo(DEADLINE);
    }
}
