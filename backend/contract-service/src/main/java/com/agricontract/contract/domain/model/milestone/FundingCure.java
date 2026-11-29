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
        int pausedDays = calendar.businessDaysBetween(pausedAt, pauseEnd);
        Instant resumedDeadline = deadline;
        while (pausedDays > 0) {
            resumedDeadline = calendar.deadline(resumedDeadline, Math.min(pausedDays, 30));
            pausedDays -= Math.min(pausedDays, 30);
        }
        return new FundingCure(resumedDeadline, null, null);
    }

    public boolean due(Instant now) {
        return pausedAt == null && decidedAt == null && !now.isBefore(deadline);
    }

    public FundingCure decided(Instant at) {
        return new FundingCure(deadline, null, at);
    }
}
