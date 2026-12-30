package com.agricontract.user.application.usecase;

import com.agricontract.user.application.service.OrganizationClock;
import com.agricontract.user.application.service.OrganizationMemberActions;
import com.agricontract.user.application.service.RequestFingerprint;
import com.agricontract.user.domain.exception.DuplicateMembershipException;
import com.agricontract.user.domain.exception.OrganizationMembershipConflictException;
import com.agricontract.user.domain.exception.OrganizationNotFoundException;
import com.agricontract.user.domain.exception.TradingRoleMismatchException;
import com.agricontract.user.domain.model.Organization;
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
import java.util.Map;
import java.util.UUID;

/**
 * acceptOrganizationInvitation and declineOrganizationInvitation (design §10.6). The invitation answers only to the
 * account whose verified email it was sent to; for anyone else it is absent (404). Accepting needs the organization's
 * trading role (403), no other organization (409, v1 one per account) and an inviter who may still give what was offered
 * (409); the member then holds it at once, without an OPERATOR.
 */
@Service
@RequiredArgsConstructor
public class AnswerOrganizationInvitationUseCaseImpl implements AnswerOrganizationInvitationUseCase {

    private final OrganizationMemberActions actions;
    private final OrganizationInvitationRepository invitations;
    private final OrganizationMembershipRepository memberships;
    private final OrganizationRepository organizations;
    private final UserProfileRepository users;
    private final Clock clock;

    @Override
    public void accept(String actorId, UUID idempotencyKey, String invitationId) {
        answer(actorId, idempotencyKey, invitationId, true);
    }

    @Override
    public void decline(String actorId, UUID idempotencyKey, String invitationId) {
        answer(actorId, idempotencyKey, invitationId, false);
    }

    private void answer(String actorId, UUID key, String invitationId, boolean accept) {
        actions.once(actorId, accept ? "ACCEPT_ORGANIZATION_INVITATION" : "DECLINE_ORGANIZATION_INVITATION", key,
                RequestFingerprint.of(invitationId), () -> {
            String organizationId = invitations.organizationIdOf(invitationId)
                    .orElseThrow(() -> OrganizationNotFoundException.invitation(invitationId));
            Organization organization = organizations.lockById(organizationId).orElseThrow();
            UserProfile caller = users.findById(new UserId(actorId)).orElseThrow();
            OrganizationInvitation invitation = invitations.findById(invitationId)
                    .filter(i -> i.getEmail().equalsIgnoreCase(caller.verifiedContactEmail()))
                    .orElseThrow(() -> OrganizationNotFoundException.invitation(invitationId));
            Instant now = OrganizationClock.now(clock);
            if (accept) {
                join(caller, organization, invitation, now);
            } else {
                invitation.decline(now);
            }
            invitations.save(invitation);
            actions.audit(actorId, organization, accept ? "MEMBER_JOINED" : "INVITATION_DECLINED", null, null,
                    Map.of("invitationId", invitationId, "memberUserId", actorId, "permissions",
                            invitation.getPermissions().stream().sorted().map(Enum::name).toList()), now);
            return null;
        });
    }

    private void join(UserProfile caller, Organization organization, OrganizationInvitation invitation, Instant now) {
        if (!caller.getRole().name().equals(organization.getTradingRole().name())) {
            throw new TradingRoleMismatchException("The organization trades as " + organization.getTradingRole());
        }
        invitation.accept(now);
        if (!organization.isVerified()) {
            throw new OrganizationMembershipConflictException(OrganizationMembershipConflictException.INVITATION,
                    "The organization is " + organization.getStatus());
        }
        requireInviterStillAllowed(organization, invitation, now);
        try {
            memberships.insert(OrganizationMembership.invited(organization.getOrganizationId(),
                    caller.getUserId().value(), invitation.getPermissions(), now));
        } catch (DuplicateMembershipException e) {
            throw new OrganizationMembershipConflictException(OrganizationMembershipConflictException.MEMBER,
                    "The account already belongs to an organization");
        }
    }

    // Read under the organization's lock: an inviter removed, suspended or replaced since may not add anyone (§10.3).
    private void requireInviterStillAllowed(Organization organization, OrganizationInvitation invitation,
                                            Instant now) {
        boolean givesAdminister = invitation.getPermissions().contains(OrganizationPermission.ADMINISTER);
        boolean allowed = memberships.findByUser(invitation.getInvitedByUserId())
                .filter(inviter -> inviter.getOrganizationId().equals(organization.getOrganizationId()))
                .filter(inviter -> inviter.permissionsInEffect(now).contains(OrganizationPermission.ADMINISTER))
                .filter(inviter -> !givesAdminister || inviter.isLegalRepresentative())
                .isPresent();
        if (!allowed) {
            throw new OrganizationMembershipConflictException(OrganizationMembershipConflictException.INVITATION,
                    "Whoever sent this invitation can no longer give these permissions");
        }
    }
}
