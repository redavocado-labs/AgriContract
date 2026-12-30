package com.agricontract.user.application.usecase;

import com.agricontract.user.application.service.OrganizationMemberActions;
import com.agricontract.user.application.service.RequestFingerprint;
import com.agricontract.user.domain.exception.OrganizationPermissionDeniedException;
import com.agricontract.user.domain.model.OrganizationMembership;
import com.agricontract.user.domain.repository.OrganizationMembershipRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.UUID;

/**
 * setMemberTradePermission (design §10.2): ADMINISTER grants or withdraws TRADE at once. The legal representative always
 * holds every permission: withdrawing theirs is refused (403).
 */
@Service
@RequiredArgsConstructor
public class SetMemberTradePermissionUseCaseImpl implements SetMemberTradePermissionUseCase {

    private final OrganizationMemberActions actions;
    private final OrganizationMembershipRepository memberships;

    @Override
    public void execute(String actorId, UUID idempotencyKey, String memberUserId, boolean granted) {
        actions.run(actorId, "SET_MEMBER_TRADE", idempotencyKey,
                RequestFingerprint.of(memberUserId, Boolean.toString(granted)), a -> {
            a.requireAdminister();
            OrganizationMembership member = actions.lockMember(a, memberUserId);
            if (member.isLegalRepresentative() && !granted) {
                throw new OrganizationPermissionDeniedException("The legal representative always holds TRADE");
            }
            if (member.setTrade(granted)) {
                memberships.update(member);
                actions.audit(actorId, a.organization(), granted ? "TRADE_GRANTED" : "TRADE_REVOKED", null, null,
                        Map.of("memberUserId", memberUserId), a.now());
            }
            return null;
        });
    }
}
