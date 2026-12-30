package com.agricontract.user.application.dto;

import com.agricontract.user.domain.model.vo.BusinessType;
import com.agricontract.user.domain.model.vo.Role;
import com.agricontract.user.domain.model.vo.VerificationStatus;
import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Builder;

import java.time.Instant;
import java.util.List;

// The owner's own view (contract MyProfile): email is shown even before it is verified, with emailVerified telling the
// client to ask for a code. Built by application.service.MyProfiles. logoUrl and pendingChange stay null: no operation
// sets a logo, and requestProfileChange is not built yet.
@Builder
public record UserProfileResponse(
        String userId,
        String organizationName,
        Role role,
        String email,
        boolean emailVerified,
        String phone,
        String address,
        VerificationStatus verificationStatus,
        Instant authorizationExpiresAt,
        String rejectionReason,
        String taxCode,
        // the contract has no null here: absent when not declared
        @JsonInclude(JsonInclude.Include.NON_NULL) BusinessType businessType,
        String province,
        String about,
        String logoUrl,
        Object pendingChange,
        String organizationId,
        List<String> organizationPermissions
) {
}
