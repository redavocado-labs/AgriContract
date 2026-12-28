package com.agricontract.inspection.application.dto;

import java.util.UUID;

public record Level15AssignmentRequestedCommand(String contractId, String milestoneId,
        int reportDueBusinessDays, String initiatedByActorId, UUID eventId, String correlationId, String eventType,
        String buyerOrganizationId, String sellerOrganizationId, InspectionGoods goods) {
    public Level15AssignmentRequestedCommand(String contractId, String milestoneId, int reportDueBusinessDays,
            String initiatedByActorId, UUID eventId, String correlationId, String eventType) {
        this(contractId, milestoneId, reportDueBusinessDays, initiatedByActorId, eventId, correlationId, eventType,
                null, null, null);
    }
}
