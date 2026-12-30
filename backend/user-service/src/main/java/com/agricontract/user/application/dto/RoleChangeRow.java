package com.agricontract.user.application.dto;

import java.time.Instant;

// targetOrganizationName: the target's name now, null when the profile no longer exists.
public record RoleChangeRow(Instant changedAt, String actorId, String targetUserId, String targetOrganizationName,
                            String oldRole, String newRole, String outcome) {
}
