package com.agricontract.user.domain.model;

import java.time.Instant;

// One row of role_change_audit (#215, #261). The table is history: since D141 a role is fixed for the account's life
// and nothing writes it any more.
public record RoleChange(Instant changedAt, String actorId, String targetUserId, String oldRole, String newRole,
                         String outcome) {
}
