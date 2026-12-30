package com.agricontract.user.application.usecase;

import com.agricontract.user.application.dto.OrganizationInvitationNotice;
import com.agricontract.user.application.dto.OrganizationInvitationResponse;
import com.agricontract.user.application.port.OrganizationNoticePublisher;
import com.agricontract.user.application.service.OrganizationClock;
import com.agricontract.user.application.service.OrganizationMemberActions;
import com.agricontract.user.application.service.RequestFingerprint;
import com.agricontract.user.domain.exception.OrganizationMembershipConflictException;
import com.agricontract.user.domain.exception.OrganizationPermissionDeniedException;
import com.agricontract.user.domain.model.Organization;
import com.agricontract.user.domain.model.OrganizationInvitation;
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
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * inviteOrganizationMember (design §10.6): a member holding ADMINISTER invites an address, valid 7 days. Only the legal
 * representative may offer ADMINISTER (403). 409 when the address already has an open invitation here or already belongs
 * to a member. Whether it belongs to another organization is not said.
 */
@Service
@RequiredArgsConstructor
public class InviteOrganizationMemberUseCaseImpl implements InviteOrganizationMemberUseCase {

    private final OrganizationMemberActions actions;
    private final OrganizationInvitationRepository invitations;
    private final OrganizationMembershipRepository memberships;
    private final OrganizationRepository organizations;
    private final OrganizationNoticePublisher publisher;
    private final UserProfileRepository users;
    private final Clock clock;

    @Override
    public OrganizationInvitationResponse execute(String actorId, UUID idempotencyKey, String email,
                                                  Set<OrganizationPermission> permissions) {
        String address = OrganizationInvitation.normalize(email);
        String fingerprint = RequestFingerprint.of(address, permissions.stream().sorted().toList().toString());
        String id = actions.run(actorId, "INVITE_ORGANIZATION_MEMBER", idempotencyKey, fingerprint, a -> {
            a.requireAdminister();
            Organization organization = a.organization();
            OrganizationInvitation invitation = OrganizationInvitation.create(UUID.randomUUID().toString(),
                    organization.getOrganizationId(), address, permissions, actorId, a.now());
            if (permissions.contains(OrganizationPermission.ADMINISTER) && !a.caller().isLegalRepresentative()) {
                throw new OrganizationPermissionDeniedException(
                        "Only the legal representative can invite someone with ADMINISTER");
            }
            if (!organization.isVerified()) {
                throw conflict("The organization is " + organization.getStatus());
            }
            if (memberships.findByOrganization(organization.getOrganizationId()).stream()
                    .map(m -> users.findById(new UserId(m.getUserId())).map(UserProfile::verifiedContactEmail))
                    .anyMatch(e -> e.filter(address::equalsIgnoreCase).isPresent())) {
                throw conflict("This address already belongs to a member");
            }
            if (invitations.existsOpen(organization.getOrganizationId(), address, a.now())) {
                throw conflict("This address already has an open invitation; cancel it first");
            }
            invitations.save(invitation);
            List<String> granted = permissions.stream().sorted().map(Enum::name).toList();
            publisher.invitation(new OrganizationInvitationNotice(invitation.getInvitationId(),
                    organization.getOrganizationId(), organization.getLegalName(), address, granted,
                    invitation.getExpiresAt(), a.now()));
            actions.audit(actorId, organization, "MEMBER_INVITED", null, null,
                    Map.of("invitationId", invitation.getInvitationId(), "permissions", granted), a.now());
            return invitation.getInvitationId();
        });
        OrganizationInvitation invitation = invitations.findById(id).orElseThrow();
        return OrganizationInvitationResponse.of(invitation, organizations.findById(invitation.getOrganizationId())
                .map(Organization::getLegalName).orElseThrow(), OrganizationClock.now(clock));
    }

    private static OrganizationMembershipConflictException conflict(String message) {
        return new OrganizationMembershipConflictException(OrganizationMembershipConflictException.INVITATION,
                message);
    }
}
