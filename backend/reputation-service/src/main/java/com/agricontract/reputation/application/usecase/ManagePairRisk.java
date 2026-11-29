package com.agricontract.reputation.application.usecase;

import com.agricontract.reputation.application.port.PairRiskExpiryPublisher;
import com.agricontract.reputation.application.port.PairRiskStore;
import com.agricontract.reputation.application.port.PairRiskStore.Detection;
import com.agricontract.reputation.application.port.PairRiskStore.PairId;
import com.agricontract.reputation.application.port.TransactionRunner;
import java.time.Instant;
import java.time.ZoneOffset;

public final class ManagePairRisk {
    private final PairRiskStore pairs;
    private final PairRiskExpiryPublisher events;
    private final TransactionRunner transactions;
    private final int reviewMonths;

    public ManagePairRisk(PairRiskStore pairs, PairRiskExpiryPublisher events,
                          TransactionRunner transactions, int reviewMonths) {
        if (reviewMonths < 1) throw new IllegalArgumentException("Elevated risk review months must be positive");
        this.pairs = pairs;
        this.events = events;
        this.transactions = transactions;
        this.reviewMonths = reviewMonths;
    }

    public void detect(Detection detection) {
        var due = detection.detectedAt().atOffset(ZoneOffset.UTC).plusMonths(reviewMonths).toInstant();
        transactions.inTransaction(() -> {
            if (pairs.claim(detection)) pairs.elevate(detection, due);
        });
    }

    public void expire(PairId pair, Instant cutoff, String correlationId) {
        transactions.inTransaction(() -> {
            if (pairs.clearExpired(pair, cutoff)) events.publish(pair, cutoff, correlationId);
        });
    }
}
