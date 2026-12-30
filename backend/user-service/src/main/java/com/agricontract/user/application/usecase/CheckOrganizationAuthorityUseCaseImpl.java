package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.OrganizationAuthorityDecision;
import com.agricontract.user.application.service.OrganizationClock;
import com.agricontract.user.domain.model.Organization;
import com.agricontract.user.domain.model.OrganizationAuthorization;
import com.agricontract.user.domain.model.OrganizationMembership;
import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.model.vo.OrganizationPermission;
import com.agricontract.user.domain.model.vo.UserId;
import com.agricontract.user.domain.repository.OrganizationAuthorizationRepository;
import com.agricontract.user.domain.repository.OrganizationMembershipRepository;
import com.agricontract.user.domain.repository.OrganizationRepository;
import com.agricontract.user.domain.repository.UserProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/**
 * checkOrganizationAuthorityInternal (design §10.3): may this user act for this organization right now. Read fresh on
 * every call, so a removal, revocation, suspension or an ended letter counts from its commit or its end; the expiry job
 * only writes the status and the emails.
 */
@Service
@RequiredArgsConstructor
public class CheckOrganizationAuthorityUseCaseImpl implements CheckOrganizationAuthorityUseCase {

    private final OrganizationMembershipRepository memberships;
    private final OrganizationRepository organizations;
    private final OrganizationAuthorizationRepository authorizations;
    private final UserProfileRepository users;
    private final Clock clock;

    @Override
    public OrganizationAuthorityDecision execute(String userId, String organizationId,
                                                 OrganizationPermission permission) {
        Instant now = OrganizationClock.now(clock);
        Optional<OrganizationMembership> found = memberships.findByUser(userId)
                .filter(m -> m.getOrganizationId().equals(organizationId));
        if (found.isEmpty()) {
            return OrganizationAuthorityDecision.refused("NOT_A_MEMBER");
        }
        OrganizationMembership member = found.get();
        Organization organization = organizations.findById(organizationId).orElseThrow();
        if (!organization.isVerified()) {
            return OrganizationAuthorityDecision.refused("ORGANIZATION_NOT_VERIFIED");
        }
        if (organization.isLockedAt(now)) {
            return OrganizationAuthorityDecision.refused("ORGANIZATION_LOCKED");
        }
        if (member.isSuspended()) {
            return OrganizationAuthorityDecision.refused("MEMBER_SUSPENDED");
        }
        if (!member.permissionsInEffect(now).contains(permission)) {
            return OrganizationAuthorityDecision.refused(member.getPermissions().contains(permission)
                    ? "AUTHORIZATION_EXPIRED" : "PERMISSION_MISSING");
        }
        return OrganizationAuthorityDecision.granted(permission == OrganizationPermission.SIGN
                ? basis(member, organization) : null);
    }

    private OrganizationAuthorityDecision.Basis basis(OrganizationMembership member, Organization organization) {
        String profileName = users.findById(new UserId(member.getUserId())).map(UserProfile::getOrganizationName)
                .orElse(member.getUserId());
        if (member.isLegalRepresentative()) {
            return new OrganizationAuthorityDecision.Basis("LEGAL_REPRESENTATIVE",
                    Objects.requireNonNullElse(organization.getLegalRepresentativeName(), profileName),
                    organization.getLegalName(), null, null, null);
        }
        Instant end = member.endOf(OrganizationPermission.SIGN);
        Optional<OrganizationAuthorization> letter = authorizations
                .findActiveByMember(organization.getOrganizationId(), member.getUserId()).stream()
                .filter(l -> l.getPermissions().contains(OrganizationPermission.SIGN)
                        && l.getExpiresAt().equals(end)).findFirst();
        return new OrganizationAuthorityDecision.Basis("AUTHORIZATION_LETTER", profileName,
                organization.getLegalName(), letter.map(OrganizationAuthorization::getAuthorizationId).orElse(null),
                letter.map(OrganizationAuthorization::getLetterNumber).orElse(null), end);
    }
}
