package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.OrganizationMemberResponse;
import com.agricontract.user.application.service.OrganizationClock;
import com.agricontract.user.domain.exception.OrganizationNotFoundException;
import com.agricontract.user.domain.model.OrganizationMembership;
import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.model.vo.OrganizationPermission;
import com.agricontract.user.domain.model.vo.UserId;
import com.agricontract.user.domain.repository.OrganizationMembershipRepository;
import com.agricontract.user.domain.repository.UserProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

// listMyOrganizationMembers: every member sees every member; emails only with ADMINISTER.
@Service
@RequiredArgsConstructor
public class ListMyOrganizationMembersUseCaseImpl implements ListMyOrganizationMembersUseCase {

    private final OrganizationMembershipRepository memberships;
    private final UserProfileRepository users;
    private final Clock clock;

    @Override
    public List<OrganizationMemberResponse> execute(String userId) {
        OrganizationMembership caller = memberships.findByUser(userId)
                .orElseThrow(() -> OrganizationNotFoundException.organization("of user " + userId));
        Instant now = OrganizationClock.now(clock);
        boolean administers = caller.permissionsInEffect(now).contains(OrganizationPermission.ADMINISTER);
        return memberships.findByOrganization(caller.getOrganizationId()).stream().map(m -> {
            Optional<UserProfile> profile = users.findById(new UserId(m.getUserId()));
            return new OrganizationMemberResponse(m.getUserId(),
                    profile.map(UserProfile::getOrganizationName).orElse(m.getUserId()),
                    administers ? profile.map(p -> p.getContactInfo().email()).orElse(null) : null,
                    m.permissionsInEffect(now).stream().sorted().map(Enum::name).toList(),
                    m.isLegalRepresentative(), m.earliestAuthorizationEnd(), m.isSuspended(), m.getJoinedAt());
        }).toList();
    }
}
