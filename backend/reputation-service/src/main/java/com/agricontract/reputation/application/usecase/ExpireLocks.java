package com.agricontract.reputation.application.usecase;

import com.agricontract.reputation.application.port.LockStateStore;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/** Scans with a stable cutoff and advances past failures; each item owns its transaction. */
@Service
public class ExpireLocks {
    private static final Logger LOG = LoggerFactory.getLogger(ExpireLocks.class);
    private final LockStateStore states;
    private final LockEventLifecycle lifecycle;

    public ExpireLocks(LockStateStore states, LockEventLifecycle lifecycle) {
        this.states = states;
        this.lifecycle = lifecycle;
    }

    public void execute(int batchSize) {
        if (batchSize < 1 || batchSize > 1000) throw new IllegalArgumentException("Expiry batch size must be 1..1000");
        String correlation = UUID.randomUUID().toString();
        Instant cutoff = states.now();
        LockStateStore.DueLock cursor = null;
        while (true) {
            var page = states.dueUsers(cutoff, cursor, batchSize);
            if (page.isEmpty()) {
                return;
            }
            for (var candidate : page) {
                try {
                    lifecycle.expire(candidate.userId(), correlation);
                } catch (RuntimeException failure) {
                    LOG.error("Lock expiry transaction failed for user {}", candidate.userId(), failure);
                }
            }
            cursor = page.getLast(); // Advance over selected rows even if a transaction failed.
        }
    }
}
