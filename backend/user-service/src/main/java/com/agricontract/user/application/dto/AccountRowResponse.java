package com.agricontract.user.application.dto;

import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.model.vo.Role;
import com.agricontract.user.domain.model.vo.VerificationStatus;

// Contract AccountRow: no contact data.
public record AccountRowResponse(String userId, String organizationName, Role role,
                                 VerificationStatus verificationStatus) {

    public static AccountRowResponse from(UserProfile profile) {
        return new AccountRowResponse(profile.getUserId().value(), profile.getOrganizationName(), profile.getRole(),
                profile.getVerificationStatus());
    }
}
