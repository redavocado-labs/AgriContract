package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.OrganizationInvitationResponse;
import com.agricontract.user.application.service.OrganizationClock;
import com.agricontract.user.domain.exception.OrganizationNotFoundException;
import com.agricontract.user.domain.exception.OrganizationPermissionDeniedException;
import com.agricontract.user.domain.model.OrganizationInvitation;
import com.agricontract.user.domain.model.OrganizationMembership;
import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.model.vo.OrganizationPermission;
import com.agricontract.user.domain.model.vo.UserId;
import com.agricontract.user.domain.repository.OrganizationInvitationRepository;
import com.agricontract.user.domain.repository.OrganizationMembershipRepository;
import com.agricontract.user.domain.repository.OrganizationRepository;
import com.agricontract.user.domain.repository.UserProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class ListOrganizationInvitationsUseCaseImpl implements ListOrganizationInvitationsUseCase {

    private final OrganizationInvitationRepository invitations;
    private final OrganizationMembershipRepository memberships;
    private final OrganizationRepository organizations;
    private final UserProfileRepository users;
    private final Clock clock;

    @Override
    public List<OrganizationInvitationResponse> sent(String userId) {
        OrganizationMembership caller = memberships.findByUser(userId)
                .orElseThrow(() -> OrganizationNotFoundException.organization("of user " + userId));
        if (!caller.permissionsInEffect(OrganizationClock.now(clock)).contains(OrganizationPermission.ADMINISTER)) {
            throw new OrganizationPermissionDeniedException("Invitations are shown to members holding ADMINISTER");
        }
        return view(invitations.findByOrganization(caller.getOrganizationId()));
    }

    @Override
    public List<OrganizationInvitationResponse> received(String userId) {
        return users.findById(new UserId(userId)).map(UserProfile::verifiedContactEmail)
                .map(email -> view(invitations.findByEmail(OrganizationInvitation.normalize(email))))
                .orElse(List.of());
    }

    private List<OrganizationInvitationResponse> view(List<OrganizationInvitation> found) {
        Instant now = OrganizationClock.now(clock);
        Map<String, String> names = new HashMap<>();
        return found.stream().map(i -> OrganizationInvitationResponse.of(i, names.computeIfAbsent(
                i.getOrganizationId(), id -> organizations.findById(id).orElseThrow().getLegalName()), now)).toList();
    }
}
