package com.agricontract.user.application.service;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;

// Dates of the organization rules (letter end date, verified since) are Vietnamese calendar dates.
public final class OrganizationClock {

    public static final ZoneId ZONE = ZoneId.of("Asia/Ho_Chi_Minh");

    private OrganizationClock() {
    }

    public static Instant now(Clock clock) {
        return Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
    }

    public static LocalDate today(Clock clock) {
        return LocalDate.now(clock.withZone(ZONE));
    }

    /**
     * A letter valid "until 30/06/2027" ends at 23:59:59.999 of that day in Vietnam (OrganizationAuthorization
     * .expiresAt); it is over when {@code now.isAfter(expiresAt)}.
     */
    public static Instant endOf(LocalDate day) {
        return day.plusDays(1).atStartOfDay(ZONE).toInstant().minusMillis(1);
    }
}
