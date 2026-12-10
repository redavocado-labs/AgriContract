package com.agricontract.reputation.application.usecase;

import com.agricontract.reputation.application.port.PairRiskStore;
import com.agricontract.reputation.application.port.PairRiskStore.DuePair;
import java.time.Clock;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/** Scans with a stable cutoff and advances past failures; each item owns its transaction. */
@Service
public class ExpirePairRisk {
    private static final Logger LOG = LoggerFactory.getLogger(ExpirePairRisk.class);
    private final PairRiskStore pairs;
    private final ManagePairRisk risk;
    private final Clock clock;

    public ExpirePairRisk(PairRiskStore pairs, ManagePairRisk risk, Clock clock) {
        this.pairs = pairs;
        this.risk = risk;
        this.clock = clock;
    }

    public void execute(int batchSize) {
        if (batchSize < 1 || batchSize > 1000) throw new IllegalArgumentException("Expiry batch size must be 1..1000");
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
