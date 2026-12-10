package com.agricontract.reputation.infrastructure.messaging;

import com.agricontract.reputation.application.usecase.ExpirePairRisk;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "reputation.pair-risk-expiry.enabled", havingValue = "true", matchIfMissing = true)
public class ExpirePairRiskJob {
    private final ExpirePairRisk expiry;
    private final int batchSize;

    public ExpirePairRiskJob(ExpirePairRisk expiry,
            @Value("${reputation.pair-risk-expiry.batch-size:100}") int batchSize) {
        if (batchSize < 1 || batchSize > 1000) throw new IllegalArgumentException("Expiry batch size must be 1..1000");
        this.expiry = expiry;
        this.batchSize = batchSize;
    }

    @Scheduled(fixedDelayString = "${reputation.pair-risk-expiry.interval:PT1M}",
            initialDelayString = "${reputation.pair-risk-expiry.interval:PT1M}")
    public void run() {
        expiry.execute(batchSize);
    }
}
