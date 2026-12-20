package com.agricontract.user.application.dto;

import java.util.UUID;

// Lock or unlock a staff account; reason is mandatory for both (StaffLockRequest).
public record StaffLockCommand(String actorId, UUID idempotencyKey, String targetUserId, String reason) {
}
