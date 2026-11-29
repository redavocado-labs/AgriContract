package com.agricontract.bank.domain.model;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

public record SuspiciousTransactionReport(
        String reportId,
        String sourceEventId,
        String buyerId,
        String sellerId,
        List<String> contractIds,
        long nearThresholdCount,
        Instant windowStart,
        Instant windowEnd,
        Instant detectedAt,
        Instant createdAt
) {
    public SuspiciousTransactionReport {
        contractIds = contractIds.stream().sorted().toList();
        // Use the same precision in the hash and the MySQL DATETIME(6) columns.
        windowStart = windowStart.truncatedTo(ChronoUnit.MICROS);
        windowEnd = windowEnd.truncatedTo(ChronoUnit.MICROS);
        detectedAt = detectedAt.truncatedTo(ChronoUnit.MICROS);
        createdAt = createdAt.truncatedTo(ChronoUnit.MICROS);
    }
}
