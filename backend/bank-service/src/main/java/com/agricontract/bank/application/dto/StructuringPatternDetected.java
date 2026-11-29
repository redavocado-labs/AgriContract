package com.agricontract.bank.application.dto;

import java.time.Instant;
import java.util.List;

public record StructuringPatternDetected(
        String sourceEventId,
        String correlationId,
        String buyerId,
        String sellerId,
        List<String> contractIds,
        long nearThresholdCount,
        Instant windowStart,
        Instant windowEnd,
        Instant detectedAt
) {
}
