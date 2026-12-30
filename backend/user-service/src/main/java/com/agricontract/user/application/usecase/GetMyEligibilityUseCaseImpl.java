package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.MyEligibilityResponse;
import com.agricontract.user.application.dto.MyEligibilityResponse.Blocker;
import com.agricontract.user.application.dto.MyEligibilityResponse.Code;
import com.agricontract.user.application.service.OrganizationClock;
import com.agricontract.user.domain.model.Organization;
import com.agricontract.user.domain.model.OrganizationMembership;
import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.model.vo.KycDocumentType;
import com.agricontract.user.domain.model.vo.OrganizationPermission;
import com.agricontract.user.domain.model.vo.Role;
import com.agricontract.user.domain.model.vo.UserId;
import com.agricontract.user.domain.repository.KycDocumentRepository;
import com.agricontract.user.domain.repository.OrganizationMembershipRepository;
import com.agricontract.user.domain.repository.OrganizationRepository;
import com.agricontract.user.domain.repository.UserProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

/**
 * getMyEligibility: the enforcement matrix (design §3) as the caller sees it. A profile VERIFIED, within its
 * authorization and not locked may list (SELLER), make an offer (BUYER) and sign. A member of an organization also
 * needs it VERIFIED and unlocked, not to be suspended, and TRADE to list or offer, SIGN to sign (§10.2, §10.3). Only
 * for display: product-service and contract-service check again on every action.
 */
@Service
@RequiredArgsConstructor
public class GetMyEligibilityUseCaseImpl implements GetMyEligibilityUseCase {

    private final UserProfileRepository users;
    private final KycDocumentRepository documents;
    private final OrganizationMembershipRepository memberships;
    private final OrganizationRepository organizations;
    private final Clock clock;

    @Override
    public MyEligibilityResponse execute(String userId) {
        UserProfile profile = users.findById(new UserId(userId))
                .orElseThrow(() -> new NoSuchElementException("User not found: " + userId));
        Instant now = OrganizationClock.now(clock);
        Optional<OrganizationMembership> member = memberships.findByUser(userId);
        Optional<Organization> organization = member.map(m -> organizations.findById(m.getOrganizationId())
                .orElseThrow());
        Set<OrganizationPermission> held = member.map(m -> m.permissionsInEffect(now)).orElse(null);

        List<Blocker> blockers = new ArrayList<>();
        if (!profile.isEmailVerified()) {
            blockers.add(new Blocker(Code.EMAIL_NOT_VERIFIED, null));
        }
        switch (profile.getVerificationStatus()) {
            case PENDING -> blockers.add(new Blocker(
                    documents.existsReadyActive(userId, KycDocumentType.BUSINESS_LICENSE) ? Code.KYC_PENDING
                            : Code.KYC_DOCUMENTS_MISSING, null));
            case REJECTED -> blockers.add(new Blocker(Code.KYC_REJECTED, null));
            case VERIFIED -> { }
        }
        Instant lockedUntil = Stream.of(profile.getLockedUntil(),
                        organization.map(Organization::getLockedUntil).orElse(null))
                .filter(Objects::nonNull).filter(until -> until.isAfter(now))
                .max(Instant::compareTo).orElse(null);
        if (lockedUntil != null) {
            blockers.add(new Blocker(Code.REPUTATION_LOCKED, lockedUntil));
        }
        boolean profileExpired = profile.getAuthorizationExpiresAt() != null
                && !profile.getAuthorizationExpiresAt().isAfter(now);
        // a suspended member holds nothing, which is not an ended letter
        boolean letterExpired = member.filter(m -> !m.isSuspended())
                .filter(m -> m.getPermissions().contains(OrganizationPermission.SIGN)
                        && !held.contains(OrganizationPermission.SIGN)).isPresent();
        // an ended letter stops signing only; the profile's own authorization stops everything
        boolean mayAct = blockers.isEmpty() && !profileExpired
                && organization.map(Organization::isVerified).orElse(true);
        if (profileExpired || letterExpired) {
            blockers.add(new Blocker(Code.AUTHORIZATION_EXPIRED, null));
        }
        boolean mayTrade = mayAct && (held == null || held.contains(OrganizationPermission.TRADE));
        return new MyEligibilityResponse(mayTrade && profile.getRole() == Role.SELLER,
                mayTrade && profile.getRole() == Role.BUYER,
                mayAct && (held == null || held.contains(OrganizationPermission.SIGN)), blockers);
    }
}
