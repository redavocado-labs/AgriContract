package com.agricontract.eventing.deadletter;

import com.fasterxml.jackson.annotation.JsonFormat;

import java.time.Instant;

/** {@code DeadLetter} of supplementary-services-api.yaml. Never the payload: it may hold personal data. */
public record DeadLetterView(
        String deadLetterId,
        String queue,
        String originalRoutingKey,
        String eventId,
        String eventType,
        String correlationId,
        String occurredAt,
        DeadLetterStatus status,
        boolean approvalRequired,
        int failureCount,
        @JsonFormat(shape = JsonFormat.Shape.STRING) Instant firstFailedAt,
        @JsonFormat(shape = JsonFormat.Shape.STRING) Instant lastFailedAt,
        String proposedBy,
        @JsonFormat(shape = JsonFormat.Shape.STRING) Instant proposedAt,
        String lastReason
) {
}
