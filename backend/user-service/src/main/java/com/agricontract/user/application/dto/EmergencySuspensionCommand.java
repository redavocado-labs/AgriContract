package com.agricontract.user.application.dto;

import java.util.UUID;

// suspendOrganizationMemberEmergency.
public record EmergencySuspensionCommand(String actorId, UUID idempotencyKey, String organizationId, String userId,
                                         String reviewId, String reason) {
}
