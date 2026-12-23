package com.agricontract.user.application.service;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class OrganizationClockTest {

    // OrganizationAuthorization.expiresAt: 23:59:59.999 ICT of the letter's date, so the screen shows that date.
    @Test
    void aLetterEndsAt235959999_ofItsDay_inVietnam() {
        assertThat(OrganizationClock.endOf(LocalDate.of(2027, 6, 30)))
                .isEqualTo(Instant.parse("2027-06-30T16:59:59.999Z"));
    }
}
