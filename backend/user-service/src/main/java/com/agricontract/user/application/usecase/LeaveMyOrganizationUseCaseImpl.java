package com.agricontract.user.application.usecase;

import com.agricontract.user.application.service.OrganizationMemberActions;
import com.agricontract.user.application.service.OrganizationNotices;
import com.agricontract.user.application.service.RequestFingerprint;
import com.agricontract.user.domain.exception.OrganizationMembershipConflictException;
import com.agricontract.user.domain.exception.OrganizationNotFoundException;
import com.agricontract.user.domain.model.OrganizationAuthorization;
import com.agricontract.user.domain.model.vo.OrganizationPermission;
import com.agricontract.user.domain.repository.OrganizationAuthorizationRepository;
import com.agricontract.user.domain.repository.OrganizationMembershipRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.UUID;

/**
 * leaveMyOrganization (design §10, "Tự rời tổ chức"): permissions and letters end at once, the account stays. 409 for
 * the legal representative, for the last member holding ADMINISTER and for a caller in no organization. A member an
 * OPERATOR suspended cannot leave either: they could come back by a new invitation without the suspension, which is why
 * only the legal representative may remove them.
 */
@Service
@RequiredArgsConstructor
public class LeaveMyOrganizationUseCaseImpl implements LeaveMyOrganizationUseCase {

    private final OrganizationMemberActions actions;
    private final OrganizationMembershipRepository memberships;
    private final OrganizationAuthorizationRepository authorizations;
    private final OrganizationNotices notices;

    @Override
    public void execute(String userId, UUID idempotencyKey) {
        try {
            actions.run(userId, "LEAVE_ORGANIZATION", idempotencyKey, RequestFingerprint.of(userId), this::leave);
        } catch (OrganizationNotFoundException e) {
            throw conflict("You are not in an organization");
        }
    }

    private String leave(OrganizationMemberActions.Acting a) {
        if (a.caller().isLegalRepresentative()) {
            throw conflict("The legal representative cannot leave; submit a change of representative");
        }
        if (a.caller().isSuspended()) {
            throw conflict("An OPERATOR suspended you; only the legal representative can remove you");
        }
        String organizationId = a.organization().getOrganizationId();
        if (a.administers() && memberships.findByOrganization(organizationId).stream()
                .filter(m -> !m.getUserId().equals(a.actorId()))
                .noneMatch(m -> m.permissionsInEffect(a.now()).contains(OrganizationPermission.ADMINISTER))) {
            throw conflict("You are the last member holding ADMINISTER; give it to another member first");
        }
        boolean signed = a.caller().permissionsInEffect(a.now()).contains(OrganizationPermission.SIGN);
        for (OrganizationAuthorization letter : authorizations.findActiveByMember(organizationId, a.actorId())) {
            // revokedBy names whoever took it away; nobody did
            letter.revoke(letter.getPermissions(), null, a.now());
            authorizations.save(letter);
        }
        memberships.delete(a.actorId());
        actions.audit(a.actorId(), a.organization(), "MEMBER_LEFT", null, null, Map.of("memberUserId", a.actorId(),
                "permissions", a.caller().getPermissions().stream().sorted().map(Enum::name).toList()), a.now());
        if (signed) {
            notices.ifNoSignerLeft(a.organization(), a.now());
        }
        return null;
    }

    private static OrganizationMembershipConflictException conflict(String message) {
        return new OrganizationMembershipConflictException(OrganizationMembershipConflictException.MEMBER, message);
    }
}
