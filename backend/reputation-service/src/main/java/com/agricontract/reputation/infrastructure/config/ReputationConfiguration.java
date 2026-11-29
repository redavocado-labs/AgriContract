package com.agricontract.reputation.infrastructure.config;
import com.agricontract.reputation.application.port.PairRiskExpiryPublisher;
import com.agricontract.reputation.application.port.PairRiskStore;
import com.agricontract.reputation.application.port.TransactionRunner;
import com.agricontract.reputation.application.usecase.ManagePairRisk;
import java.time.Clock;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
@Configuration
public class ReputationConfiguration {
    @Bean public Clock reputationClock() { return Clock.systemUTC(); }

    @Bean
    ManagePairRisk managePairRisk(PairRiskStore pairs, PairRiskExpiryPublisher events, TransactionRunner transactions,
                                  @Value("${reputation.elevated-risk-review-months:6}") int reviewMonths) {
        return new ManagePairRisk(pairs, events, transactions, reviewMonths);
    }
}
