package com.agricontract.inspection.application.dto;

import java.time.Instant;
import java.util.UUID;

public record Level15AssignmentCancelledCommand(String contractId, String milestoneId, Instant cancelledAt,
        String correlationId, UUID eventId, String eventType) {
}
