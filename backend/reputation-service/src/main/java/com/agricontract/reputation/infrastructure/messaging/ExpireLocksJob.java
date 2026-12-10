package com.agricontract.reputation.infrastructure.messaging;

import com.agricontract.reputation.application.usecase.ExpireLocks;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "reputation.lock-expiry.enabled", havingValue = "true", matchIfMissing = true)
public class ExpireLocksJob {
    private final ExpireLocks expiry;
    private final int batchSize;

    public ExpireLocksJob(ExpireLocks expiry,
            @Value("${reputation.lock-expiry.batch-size:100}") int batchSize) {
        if (batchSize < 1 || batchSize > 1000) throw new IllegalArgumentException("Expiry batch size must be 1..1000");
        this.expiry = expiry;
        this.batchSize = batchSize;
    }

    @Scheduled(fixedDelayString = "${reputation.lock-expiry.interval:PT1M}",
            initialDelayString = "${reputation.lock-expiry.interval:PT1M}")
    public void run() {
        expiry.execute(batchSize);
    }
}
