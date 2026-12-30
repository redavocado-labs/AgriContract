package com.agricontract.user.application.dto;

import java.time.Instant;
import java.util.List;

// OrganizationMember. email only for a caller holding ADMINISTER. authorizationExpiresAt: the earliest end of what the
// member's letters grant.
public record OrganizationMemberResponse(String userId, String displayName, String email, List<String> permissions,
                                         boolean isLegalRepresentative, Instant authorizationExpiresAt,
                                         boolean suspended, Instant joinedAt) {
}
