package com.agricontract.user.application.usecase;

import com.agricontract.user.application.service.OrganizationMemberActions;
import com.agricontract.user.application.service.OrganizationNotices;
import com.agricontract.user.application.service.RequestFingerprint;
import com.agricontract.user.domain.exception.OrganizationMembershipConflictException;
import com.agricontract.user.domain.model.OrganizationAuthorization;
import com.agricontract.user.domain.model.OrganizationMembership;
import com.agricontract.user.domain.model.vo.AuthorizationRevoker;
import com.agricontract.user.domain.model.vo.OrganizationPermission;
import com.agricontract.user.domain.repository.OrganizationAuthorizationRepository;
import com.agricontract.user.domain.repository.OrganizationMembershipRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.UUID;

/**
 * removeOrganizationMember (design §10.4): effective at once, no OPERATOR step; what the member did stays in the audit
 * trail. Refused with 409 for the legal representative and for the caller (leaving is its own operation). Only the legal
 * representative removes a member an OPERATOR suspended: the suspension was asked for on the representative's side, and
 * another administrator could undo it by removing and inviting them again.
 */
@Service
@RequiredArgsConstructor
public class RemoveOrganizationMemberUseCaseImpl implements RemoveOrganizationMemberUseCase {

    private final OrganizationMemberActions actions;
    private final OrganizationMembershipRepository memberships;
    private final OrganizationAuthorizationRepository authorizations;
    private final OrganizationNotices notices;

    @Override
    public void execute(String actorId, UUID idempotencyKey, String memberUserId) {
        actions.run(actorId, "REMOVE_ORGANIZATION_MEMBER", idempotencyKey, RequestFingerprint.of(memberUserId), a -> {
            a.requireAdminister();
            OrganizationMembership member = actions.lockMember(a, memberUserId);
            if (member.isLegalRepresentative()) {
                throw conflict("The legal representative cannot be removed; submit a change of representative");
            }
            if (memberUserId.equals(actorId)) {
                throw conflict("You cannot remove yourself");
            }
            if (member.isSuspended() && !a.caller().isLegalRepresentative()) {
                throw conflict("An OPERATOR suspended this member; only the legal representative can remove them");
            }
            boolean signed = member.permissionsInEffect(a.now()).contains(OrganizationPermission.SIGN);
            String organizationId = a.organization().getOrganizationId();
            for (OrganizationAuthorization letter : authorizations.findActiveByMember(organizationId, memberUserId)) {
                letter.revoke(letter.getPermissions(), a.caller().isLegalRepresentative()
                        ? AuthorizationRevoker.LEGAL_REPRESENTATIVE : AuthorizationRevoker.ADMINISTER, a.now());
                authorizations.save(letter);
            }
            memberships.delete(memberUserId);
            actions.audit(actorId, a.organization(), "MEMBER_REMOVED", null, null, Map.of("memberUserId",
                    memberUserId, "permissions", member.getPermissions().stream().sorted().map(Enum::name).toList()),
                    a.now());
            notices.removed(a.organization(), memberUserId, a.now());
            if (signed) {
                notices.ifNoSignerLeft(a.organization(), a.now());
            }
            return null;
        });
    }

    private static OrganizationMembershipConflictException conflict(String message) {
        return new OrganizationMembershipConflictException(OrganizationMembershipConflictException.MEMBER, message);
    }
}
