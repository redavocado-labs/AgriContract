package com.agricontract.user.application.service;

import com.agricontract.user.application.dto.UserProfileResponse;
import com.agricontract.user.domain.model.OrganizationMembership;
import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.repository.OrganizationMembershipRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

// The owner's view of a profile (contract MyProfile): the profile and what its owner may do right now for their
// organization, null and empty before they belong to one.
@Component
@RequiredArgsConstructor
public class MyProfiles {

    private final OrganizationMembershipRepository memberships;
    private final Clock clock;

    public UserProfileResponse of(UserProfile profile) {
        Optional<OrganizationMembership> membership = memberships.findByUser(profile.getUserId().value());
        Instant now = OrganizationClock.now(clock);
        return UserProfileResponse.builder()
                .userId(profile.getUserId().value())
                .organizationName(profile.getOrganizationName())
                .role(profile.getRole())
                .email(profile.getContactInfo().email())
                .emailVerified(profile.isEmailVerified())
                .phone(profile.getContactInfo().phone())
                .address(profile.getContactInfo().address())
                .verificationStatus(profile.getVerificationStatus())
                .authorizationExpiresAt(profile.getAuthorizationExpiresAt())
                .rejectionReason(profile.getRejectionReason())
                .taxCode(profile.getDetails().taxCode())
                .businessType(profile.getDetails().businessType())
                .province(profile.getDetails().province())
                .about(profile.getDetails().about())
                .organizationId(membership.map(OrganizationMembership::getOrganizationId).orElse(null))
                .organizationPermissions(membership.map(m -> m.permissionsInEffect(now).stream().sorted()
                        .map(Enum::name).toList()).orElse(List.of()))
                .build();
    }
}
