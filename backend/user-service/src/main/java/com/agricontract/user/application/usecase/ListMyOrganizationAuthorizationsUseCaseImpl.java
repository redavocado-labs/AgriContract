package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.OrganizationAuthorizationResponse;
import com.agricontract.user.application.service.OrganizationClock;
import com.agricontract.user.domain.exception.OrganizationNotFoundException;
import com.agricontract.user.domain.model.OrganizationMembership;
import com.agricontract.user.domain.repository.OrganizationAuthorizationRepository;
import com.agricontract.user.domain.repository.OrganizationMembershipRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

// listMyOrganizationAuthorizations: every letter of the caller's organization, newest first; every member sees them.
@Service
@RequiredArgsConstructor
public class ListMyOrganizationAuthorizationsUseCaseImpl implements ListMyOrganizationAuthorizationsUseCase {

    private final OrganizationMembershipRepository memberships;
    private final OrganizationAuthorizationRepository authorizations;
    private final Clock clock;

    @Override
    public List<OrganizationAuthorizationResponse> execute(String userId) {
        OrganizationMembership caller = memberships.findByUser(userId)
                .orElseThrow(() -> OrganizationNotFoundException.organization("of user " + userId));
        Instant now = OrganizationClock.now(clock);
        return authorizations.findByOrganization(caller.getOrganizationId()).stream()
                .map(letter -> OrganizationAuthorizationResponse.of(letter, now)).toList();
    }
}
