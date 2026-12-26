package com.agricontract.inspection.infrastructure.config;

import com.agricontract.inspection.application.usecase.ManageLevel2Organisations;
import com.agricontract.inspection.application.usecase.ReadLevel2Commissions;
import com.agricontract.inspection.application.port.Level2Identity;
import com.agricontract.inspection.infrastructure.persistence.JdbcLevel2OrganisationIdempotency;
import java.time.Clock;
import java.time.Instant;
import java.util.function.Function;
import com.agricontract.calendar.VietnamBusinessDays;
import com.agricontract.eventing.outbox.OutboxWriter;
import com.agricontract.inspection.application.usecase.InitiateLevel2Inspection;
import com.agricontract.inspection.application.port.TransactionRunner;
import com.agricontract.inspection.infrastructure.client.InternalUserEligibilityClient;
import com.agricontract.inspection.infrastructure.messaging.Level2CommissionOutbox;
import com.agricontract.inspection.infrastructure.persistence.JdbcLevel2Commissions;
import com.agricontract.inspection.infrastructure.persistence.JdbcLevel2OrganizationDirectory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

@Configuration(proxyBeanMethods = false)
public class Level2CommissionConfiguration {
    @Bean
    Function<Instant, Instant> level2ReportDeadline(VietnamBusinessDays calendar,
            @Value("${inspection.level2.buffer-window-days:10}") int days) {
        if (days < 1 || days > 30) throw new IllegalArgumentException("Level 2 buffer must be 1..30 business days");
        return requestedAt -> calendar.deadline(requestedAt, days);
    }

    @Bean InitiateLevel2Inspection level2CommissionService(JdbcTemplate jdbc, OutboxWriter outbox,
            ObjectProvider<InternalUserEligibilityClient> users, Function<Instant, Instant> level2ReportDeadline, TransactionRunner transactions,
            @Value("${inspection.level2.intake-address:}") String intakeAddress) {
        return new InitiateLevel2Inspection(id -> {
            var client = users.getIfAvailable();
            if (client == null) throw new IllegalStateException("User Service email integration unavailable");
            return client.get(id);
        }, new JdbcLevel2OrganizationDirectory(jdbc),
                new JdbcLevel2Commissions(jdbc), new Level2CommissionOutbox(outbox),
                level2ReportDeadline, intakeAddress, transactions);
    }

    @Bean ManageLevel2Organisations level2Organisations(
            JdbcTemplate jdbc, Level2Identity identity, TransactionRunner transactions, Clock clock) {
        return new ManageLevel2Organisations(new JdbcLevel2OrganizationDirectory(jdbc),
                new JdbcLevel2OrganisationIdempotency(jdbc),identity,transactions,clock);
    }
    @Bean ReadLevel2Commissions level2CommissionReads(
            JdbcTemplate jdbc, Level2Identity identity, TransactionRunner transactions) {
        return new ReadLevel2Commissions(new JdbcLevel2Commissions(jdbc),identity,transactions);
    }
}
