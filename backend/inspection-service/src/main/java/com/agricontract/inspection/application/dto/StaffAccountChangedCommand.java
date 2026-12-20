package com.agricontract.inspection.application.dto;

import java.time.Instant;
import java.util.UUID;

public record StaffAccountChangedCommand(UUID eventId, String eventType, String correlationId,
                                         String userId, String role, Action action, Instant authorizationExpiresAt) {
    public enum Action { CREATED, LOCKED, UNLOCKED, LICENCE_SHORTENED }
}
