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
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * revokeMemberAuthorization (design §10.4): ADMINISTER or the legal representative withdraws SIGN and/or ADMINISTER at
 * once, on every letter that grants them. 409 when the member holds none of them, is the legal representative, or is the
 * caller and the last one holding ADMINISTER.
 */
@Service
@RequiredArgsConstructor
public class RevokeMemberAuthorizationUseCaseImpl implements RevokeMemberAuthorizationUseCase {

    private final OrganizationMemberActions actions;
    private final OrganizationMembershipRepository memberships;
    private final OrganizationAuthorizationRepository authorizations;
    private final OrganizationNotices notices;

    @Override
    public void execute(String actorId, UUID idempotencyKey, String memberUserId,
                        Set<OrganizationPermission> permissions, String reason) {
        if (permissions.isEmpty() || permissions.contains(OrganizationPermission.TRADE)) {
            throw new IllegalArgumentException("permissions must be SIGN and/or ADMINISTER");
        }
        String fingerprint = RequestFingerprint.of(memberUserId,
                permissions.stream().sorted().toList().toString(), Objects.toString(reason));
        actions.run(actorId, "REVOKE_MEMBER_AUTHORIZATION", idempotencyKey, fingerprint, a -> {
            a.requireAdminister();
            OrganizationMembership member = actions.lockMember(a, memberUserId);
            if (member.isLegalRepresentative()) {
                throw conflict("The legal representative always holds every permission");
            }
            boolean signed = member.permissionsInEffect(a.now()).contains(OrganizationPermission.SIGN);
            Set<OrganizationPermission> revoked = member.revoke(permissions);
            if (revoked.isEmpty()) {
                throw conflict("The member holds none of these permissions");
            }
            String organizationId = a.organization().getOrganizationId();
            if (memberUserId.equals(actorId) && revoked.contains(OrganizationPermission.ADMINISTER)
                    && memberships.findByOrganization(organizationId).stream()
                    .noneMatch(m -> !m.getUserId().equals(actorId)
                            && m.permissionsInEffect(a.now()).contains(OrganizationPermission.ADMINISTER))) {
                throw conflict("You are the last member holding ADMINISTER");
            }
            memberships.update(member);
            for (OrganizationAuthorization letter : authorizations.findActiveByMember(organizationId, memberUserId)) {
                if (letter.revoke(revoked, a.caller().isLegalRepresentative()
                        ? AuthorizationRevoker.LEGAL_REPRESENTATIVE : AuthorizationRevoker.ADMINISTER, a.now())) {
                    authorizations.save(letter);
                }
            }
            actions.audit(actorId, a.organization(), "AUTHORIZATION_REVOKED", null, reason, Map.of("memberUserId",
                    memberUserId, "permissions", revoked.stream().sorted().map(Enum::name).toList()), a.now());
            if (signed && revoked.contains(OrganizationPermission.SIGN)) {
                notices.ifNoSignerLeft(a.organization(), a.now());
            }
            return null;
        });
    }

    private static OrganizationMembershipConflictException conflict(String message) {
        return new OrganizationMembershipConflictException(OrganizationMembershipConflictException.MEMBER, message);
    }
}
