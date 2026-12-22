package com.agricontract.user.domain.model.vo;

import java.time.Duration;

// payload.stage of notification.inspector_licence_reminder_requested: 7 and 2 days before the licence expires (§13).
public enum LicenceReminderStage {
    DAYS_7(Duration.ofDays(7)),
    DAYS_2(Duration.ofDays(2));

    private final Duration before;

    LicenceReminderStage(Duration before) {
        this.before = before;
    }

    public Duration before() {
        return before;
    }

    // The stage due when `left` remains before expiry, or null when no reminder is due yet. A run that missed the
    // 7-day mark inside the last 2 days sends only DAYS_2.
    public static LicenceReminderStage dueFor(Duration left) {
        if (left.isNegative() || left.isZero()) {
            return null;
        }
        if (left.compareTo(DAYS_2.before) <= 0) {
            return DAYS_2;
        }
        return left.compareTo(DAYS_7.before) <= 0 ? DAYS_7 : null;
    }
}
