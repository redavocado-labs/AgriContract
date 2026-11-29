package com.agricontract.reputation.infrastructure.messaging;

import com.agricontract.reputation.application.port.PairRiskStore;
import com.agricontract.reputation.application.port.PairRiskStore.DuePair;
import com.agricontract.reputation.application.usecase.ManagePairRisk;
import java.time.Clock;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "reputation.pair-risk-expiry.enabled", havingValue = "true", matchIfMissing = true)
public class ExpirePairRiskJob {
    private static final Logger LOG = LoggerFactory.getLogger(ExpirePairRiskJob.class);
    private final PairRiskStore pairs;
    private final ManagePairRisk risk;
    private final Clock clock;
    private final int batchSize;

    public ExpirePairRiskJob(PairRiskStore pairs, ManagePairRisk risk, Clock clock,
                             @Value("${reputation.pair-risk-expiry.batch-size:100}") int batchSize) {
        if (batchSize < 1 || batchSize > 1000) throw new IllegalArgumentException("Expiry batch size must be 1..1000");
        this.pairs = pairs;
        this.risk = risk;
        this.clock = clock;
        this.batchSize = batchSize;
    }

    @Scheduled(fixedDelayString = "${reputation.pair-risk-expiry.interval:PT1M}",
            initialDelayString = "${reputation.pair-risk-expiry.interval:PT1M}")
    public void run() {
        var cutoff = clock.instant();
        var correlationId = UUID.randomUUID().toString();
        DuePair after = null;
        while (true) {
            var page = pairs.findDue(cutoff, after, batchSize);
            if (page.isEmpty()) return;
            for (var candidate : page) {
                try {
                    risk.expire(candidate.pair(), cutoff, correlationId);
                } catch (RuntimeException failure) {
                    LOG.error("Pair risk expiry transaction failed; retry on the next scheduled run (correlationId={})",
                            correlationId);
                }
            }
            after = page.getLast();
        }
    }
}
