package com.agricontract.inspection.infrastructure.config;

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
    @Bean InitiateLevel2Inspection level2CommissionService(JdbcTemplate jdbc, OutboxWriter outbox,
            ObjectProvider<InternalUserEligibilityClient> users, VietnamBusinessDays calendar, TransactionRunner transactions,
            @Value("${inspection.level2.intake-address:}") String intakeAddress) {
        return new InitiateLevel2Inspection(id -> {
            var client = users.getIfAvailable();
            if (client == null) throw new IllegalStateException("User Service email integration unavailable");
            return client.get(id);
        }, new JdbcLevel2OrganizationDirectory(jdbc),
                new JdbcLevel2Commissions(jdbc), new Level2CommissionOutbox(outbox),
                requestedAt -> calendar.deadline(requestedAt, 10), intakeAddress, transactions);
    }
}
