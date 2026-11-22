package com.agricontract.inspection.infrastructure.config;

import com.agricontract.eventing.outbox.OutboxWriter;
import com.agricontract.inspection.application.port.TransactionRunner;
import com.agricontract.inspection.application.usecase.InitiateLevel2Inspection;
import com.agricontract.inspection.infrastructure.client.InternalUserEligibilityClient;
import com.agricontract.inspection.infrastructure.messaging.Level2CommissionOutbox;
import com.agricontract.inspection.infrastructure.persistence.JdbcLevel2Commissions;
import com.agricontract.inspection.infrastructure.persistence.JdbcLevel2OrganizationDirectory;
import com.agricontract.inspection.infrastructure.security.Level2ActorContext;
import java.time.Clock;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/** No transport is exposed. Missing authoritative contract data fails closed. */
@Configuration(proxyBeanMethods = false)
public class Level2CommissionConfiguration {
    @Bean
    InitiateLevel2Inspection level2CommissionService(JdbcTemplate jdbc, OutboxWriter outbox,
            ObjectProvider<InternalUserEligibilityClient> users, TransactionRunner transactions, Clock clock,
            @Value("${inspection.level2.intake-address:}") String intakeAddress) {
        InitiateLevel2Inspection.Contracts unavailable = contractId -> {
            throw new IllegalStateException("Authoritative Level 2 contract routing interface unavailable");
        };
        InitiateLevel2Inspection.VerifiedEmails verifiedEmails = userId -> {
            var client = users.getIfAvailable();
            if (client == null) throw new IllegalStateException("Verified email source unavailable");
            return client.get(userId);
        };
        return new InitiateLevel2Inspection(new Level2ActorContext(), unavailable, verifiedEmails,
                new JdbcLevel2OrganizationDirectory(jdbc), new JdbcLevel2Commissions(jdbc),
                new Level2CommissionOutbox(outbox), transactions, clock, intakeAddress);
    }
}
