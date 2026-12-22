package com.agricontract.user.application.dto;

import java.time.Instant;
import java.util.UUID;

// setInspectorLicence: authorizationExpiresAt null = a licence with no expiry; reason is required only to shorten it.
public record SetInspectorLicenceCommand(String actorId, UUID idempotencyKey, String targetUserId,
                                         Instant authorizationExpiresAt, String reason) {
}
