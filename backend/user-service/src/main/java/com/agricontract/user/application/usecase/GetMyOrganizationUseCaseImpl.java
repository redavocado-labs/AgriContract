package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.MyOrganizationResponse;
import com.agricontract.user.application.service.OrganizationClock;
import com.agricontract.user.domain.exception.OrganizationNotFoundException;
import com.agricontract.user.domain.model.Organization;
import com.agricontract.user.domain.model.OrganizationMembership;
import com.agricontract.user.domain.repository.OrganizationMembershipRepository;
import com.agricontract.user.domain.repository.OrganizationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;

// getMyOrganization: the caller's organization and their permissions in effect right now; 404 before they have one.
@Service
@RequiredArgsConstructor
public class GetMyOrganizationUseCaseImpl implements GetMyOrganizationUseCase {

    private final OrganizationMembershipRepository memberships;
    private final OrganizationRepository organizations;
    private final Clock clock;

    @Override
    public MyOrganizationResponse execute(String userId) {
        OrganizationMembership membership = memberships.findByUser(userId)
                .orElseThrow(() -> OrganizationNotFoundException.organization("of user " + userId));
        Organization organization = organizations.findById(membership.getOrganizationId())
                .orElseThrow(() -> OrganizationNotFoundException.organization(membership.getOrganizationId()));
        Instant now = OrganizationClock.now(clock);
        return new MyOrganizationResponse(organization.getOrganizationId(), organization.getLegalName(),
                organization.getTaxCode(), organization.getType().name(), organization.getTradingRole().name(),
                organization.getStatus().name(), organization.getAddress(), organization.maskedBankAccount(),
                organization.getLockedUntil(),
                organization.getLegalRepresentativeName(), organization.getLegalRepresentativeUserId() != null,
                membership.isLegalRepresentative(),
                membership.permissionsInEffect(now).stream().sorted().map(Enum::name).toList(),
                membership.earliestAuthorizationEnd(),
                (int) memberships.countSigners(organization.getOrganizationId(), now), null);
    }
}
