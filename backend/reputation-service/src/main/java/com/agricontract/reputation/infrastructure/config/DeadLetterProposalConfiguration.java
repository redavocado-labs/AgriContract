package com.agricontract.reputation.infrastructure.config;

import com.agricontract.eventing.deadletter.DeadLetters;
import com.agricontract.reputation.application.port.DeadLetterProposals;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class DeadLetterProposalConfiguration {
    @Bean
    DeadLetterProposals deadLetterProposals(DeadLetters deadLetters) {
        return (userId, eventId) -> deadLetters.cancelProposalsOf(userId.toString(), eventId);
    }
}
