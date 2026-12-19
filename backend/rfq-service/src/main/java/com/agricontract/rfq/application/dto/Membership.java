package com.agricontract.rfq.application.dto;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

/** OrganizationMembershipInternal (user-service getOrganizationMembershipInternal, D132). */
public record Membership(UUID userId, UUID organizationId, String organizationName, String tradingRole,
                         String organizationStatus, Instant lockedUntil, Set<String> permissions, boolean suspended) {
    public Membership {
        permissions = Set.copyOf(permissions);
    }
}
