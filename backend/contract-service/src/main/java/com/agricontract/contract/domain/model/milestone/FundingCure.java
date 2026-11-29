package com.agricontract.contract.domain.model.milestone;

import com.agricontract.calendar.VietnamBusinessDays;

import java.time.Instant;

public record FundingCure(Instant deadline, Instant pausedAt, Instant decidedAt) {
    public static final String INSUFFICIENT_BALANCE = "INSUFFICIENT_BALANCE";

    public FundingCure accountForFailure(String reason, Instant now, VietnamBusinessDays calendar) {
        if (decidedAt != null) {
            return this;
        }
        if (!INSUFFICIENT_BALANCE.equals(reason)) {
            return pausedAt == null ? new FundingCure(deadline, now, null) : this;
        }
        if (pausedAt == null) {
            return this;
        }
        Instant pauseEnd = now.isAfter(pausedAt) ? now : pausedAt;
        int pausedDays = businessDaysTouched(pausedAt, pauseEnd, calendar);
        Instant resumedDeadline = deadline;
        while (pausedDays > 0) {
            resumedDeadline = calendar.deadline(resumedDeadline, Math.min(pausedDays, 30));
            pausedDays -= Math.min(pausedDays, 30);
        }
        return new FundingCure(resumedDeadline, null, null);
    }

    /**
     * Rounded up (Cường 30/11/2026): every Vietnam business day a bank or system failure touched is given back, so a
     * five-hour outage on a Monday moves the deadline one business day. A pause wholly on a weekend or holiday gives
     * nothing back, because the buyer lost no business time.
     */
    static int businessDaysTouched(Instant from, Instant to, VietnamBusinessDays calendar) {
        boolean firstDay = calendar.isBusinessDay(from.atZone(VietnamBusinessDays.ICT).toLocalDate());
        return calendar.businessDaysBetween(from, to) + (firstDay ? 1 : 0);
    }

    public boolean due(Instant now) {
        return pausedAt == null && decidedAt == null && !now.isBefore(deadline);
    }

    public FundingCure decided(Instant at) {
        return new FundingCure(deadline, null, at);
    }

    /** MilestoneResponse.fundingCure.status (#239). */
    public FundingCureStatus status() {
        if (decidedAt != null) {
            return FundingCureStatus.BREACH_DECIDED;
        }
        return pausedAt != null ? FundingCureStatus.PAUSED : FundingCureStatus.RUNNING;
    }

    /** The deadline a reader is shown: none while the clock is stopped by a bank or system failure. */
    public Instant shownDeadline() {
        return status() == FundingCureStatus.PAUSED ? null : deadline;
    }

    /**
     * Whether the window still means something for this funding status: a window the buyer cured in time is over
     * once the batch is LOCKED, while a decided breach stays on record.
     */
    public boolean shownFor(FundingStatus fundingStatus) {
        return decidedAt != null || fundingStatus != FundingStatus.LOCKED;
    }
}
