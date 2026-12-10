package com.agricontract.inspection.application.dto;

import java.util.UUID;

public record Level15AssignmentRequestedCommand(String contractId, String milestoneId,
        int reportDueBusinessDays, String initiatedByActorId, UUID eventId, String correlationId, String eventType) {
}
