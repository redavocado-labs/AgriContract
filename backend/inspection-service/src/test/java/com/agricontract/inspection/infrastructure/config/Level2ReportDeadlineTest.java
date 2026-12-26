package com.agricontract.inspection.infrastructure.config;

import com.agricontract.calendar.VietnamBusinessDays;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import com.agricontract.eventing.outbox.OutboxWriter;
import com.agricontract.inspection.application.port.Level2Identity;
import com.agricontract.inspection.application.port.TransactionRunner;
import java.time.Clock;
import java.util.function.Function;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.mock;

class Level2ReportDeadlineTest {
    private final Level2CommissionConfiguration configuration = new Level2CommissionConfiguration();
    private final VietnamBusinessDays calendar = new VietnamBusinessDays(Set.of(LocalDate.parse("2026-11-23")));

    @Test void configuredWindowUsesBusinessCalendar() {
        var start = Instant.parse("2026-11-20T03:00:00Z");
        assertThat(configuration.level2ReportDeadline(calendar, 2).apply(start))
                .isEqualTo(Instant.parse("2026-11-25T16:59:59.999Z"));
        assertThat(configuration.level2ReportDeadline(calendar, 10).apply(start))
                .isEqualTo(calendar.deadline(start, 10));
    }

    @Test void invalidWindowsFailAtStartup() {
        assertThatThrownBy(() -> configuration.level2ReportDeadline(calendar, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> configuration.level2ReportDeadline(calendar, 31)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test void springBindsConfiguredWindow() {
        new ApplicationContextRunner().withUserConfiguration(Level2CommissionConfiguration.class)
                .withBean(VietnamBusinessDays.class, () -> calendar)
                .withBean(JdbcTemplate.class, () -> mock(JdbcTemplate.class))
                .withBean(OutboxWriter.class, () -> mock(OutboxWriter.class))
                .withBean(Level2Identity.class, () -> mock(Level2Identity.class))
                .withBean(TransactionRunner.class, () -> mock(TransactionRunner.class))
                .withBean(Clock.class, Clock::systemUTC)
                .withPropertyValues("inspection.level2.buffer-window-days=2")
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    @SuppressWarnings("unchecked")
                    Function<Instant, Instant> deadline = context.getBean("level2ReportDeadline", Function.class);
                    assertThat(deadline.apply(Instant.parse("2026-11-20T03:00:00Z")))
                            .isEqualTo(Instant.parse("2026-11-25T16:59:59.999Z"));
                });
    }
}
