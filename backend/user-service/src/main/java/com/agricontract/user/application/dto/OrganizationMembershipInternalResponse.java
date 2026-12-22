package com.agricontract.user.application.dto;

import java.time.Instant;
import java.util.List;

// Contract OrganizationMembershipInternal (getOrganizationMembershipInternal).
public record OrganizationMembershipInternalResponse(String userId, String organizationId, String organizationName,
                                                     String tradingRole, String organizationStatus,
                                                     Instant lockedUntil, List<String> permissions,
                                                     boolean suspended) {
}
