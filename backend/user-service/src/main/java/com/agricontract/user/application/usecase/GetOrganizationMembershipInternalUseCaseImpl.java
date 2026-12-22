package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.OrganizationMembershipInternalResponse;
import com.agricontract.user.application.service.OrganizationClock;
import com.agricontract.user.domain.exception.OrganizationNotFoundException;
import com.agricontract.user.domain.model.Organization;
import com.agricontract.user.domain.model.OrganizationMembership;
import com.agricontract.user.domain.model.vo.MembershipStatus;
import com.agricontract.user.domain.repository.OrganizationMembershipRepository;
import com.agricontract.user.domain.repository.OrganizationRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Clock;

/**
 * getOrganizationMembershipInternal: the organization a user belongs to and the permissions in effect now. product-
 * service reads it when a seller creates a listing (the listing belongs to the organization, D132) and when a user
 * proposes a category. 404 when the user is in no organization. lockedUntil stays null until the reputation lock
 * projection per organization exists (#837).
 */
@Service
@RequiredArgsConstructor
public class GetOrganizationMembershipInternalUseCaseImpl implements GetOrganizationMembershipInternalUseCase {

    private final OrganizationMembershipRepository memberships;
    private final OrganizationRepository organizations;
    private final Clock clock;

    @Override
    public OrganizationMembershipInternalResponse execute(String userId) {
        OrganizationMembership membership = memberships.findByUser(userId)
                .orElseThrow(() -> OrganizationNotFoundException.organization("of user " + userId));
        Organization organization = organizations.findById(membership.getOrganizationId())
                .orElseThrow(() -> OrganizationNotFoundException.organization(membership.getOrganizationId()));
        return new OrganizationMembershipInternalResponse(userId, organization.getOrganizationId(),
                organization.getLegalName(), organization.getTradingRole().name(), organization.getStatus().name(),
                null, membership.permissionsInEffect(OrganizationClock.now(clock)).stream().sorted()
                .map(Enum::name).toList(), membership.getStatus() == MembershipStatus.SUSPENDED);
    }
}
