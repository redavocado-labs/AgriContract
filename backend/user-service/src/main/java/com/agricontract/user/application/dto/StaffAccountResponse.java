package com.agricontract.user.application.dto;

import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.model.vo.Role;

import java.time.Instant;

// Contract StaffAccount. displayName is the profile name; authorizationExpiresAt only for an INSPECTOR.
public record StaffAccountResponse(String userId, String email, String displayName, Role role, boolean enabled,
                                   Instant authorizationExpiresAt, Instant createdAt, Instant lockedAt) {

    public static StaffAccountResponse from(UserProfile profile) {
        return new StaffAccountResponse(profile.getUserId().value(), profile.getContactInfo().email(),
                profile.getOrganizationName(), profile.getRole(), !profile.isStaffLocked(),
                profile.getRole() == Role.INSPECTOR ? profile.getAuthorizationExpiresAt() : null,
                profile.getCreatedAt(), profile.getStaffLockedAt());
    }
}
