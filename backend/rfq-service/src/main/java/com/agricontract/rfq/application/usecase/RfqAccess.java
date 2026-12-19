package com.agricontract.rfq.application.usecase;

import com.agricontract.rfq.application.dto.Actor;
import com.agricontract.rfq.application.dto.Membership;
import com.agricontract.rfq.application.exception.RfqAccessDeniedException;
import com.agricontract.rfq.application.port.MembershipPort;
import com.agricontract.rfq.domain.model.Rfq;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * x-auth BUYER plus the organization checks of D132, asked on every request so a removed member loses access at
 * once: reads need a member of a BUYER organization; writes also need the TRADE permission, a VERIFIED organization
 * and no lock. Every member of the organization sees all of its RFQs.
 */
@Component
@RequiredArgsConstructor
public class RfqAccess {

    private final MembershipPort memberships;
    private final Clock clock;

    public Membership reader(Actor actor) {
        return member(actor, false);
    }

    public Membership trader(Actor actor) {
        return member(actor, true);
    }

    public void requireOwner(Rfq rfq, Membership membership) {
        if (!rfq.buyerOrganizationId().equals(membership.organizationId())) {
            throw new RfqAccessDeniedException("NOT_RFQ_OWNER", "The RFQ belongs to another organization");
        }
    }

    private Membership member(Actor actor, boolean trade) {
        if (!actor.roles().contains("BUYER")) {
            throw new RfqAccessDeniedException("ROLE_FORBIDDEN", "Requires role BUYER");
        }
        Membership membership = memberships.find(actor.userId())
                .orElseThrow(() -> new RfqAccessDeniedException("NOT_ORGANIZATION_MEMBER",
                        "The caller is not a member of an organization"));
        if (membership.suspended()) {
            throw new RfqAccessDeniedException("MEMBER_SUSPENDED", "The member is suspended");
        }
        if (!"BUYER".equals(membership.tradingRole())) {
            throw new RfqAccessDeniedException("ROLE_FORBIDDEN", "Requires a buyer organization");
        }
        if (!trade) {
            return membership;
        }
        if (!membership.permissions().contains("TRADE")) {
            throw new RfqAccessDeniedException("TRADE_PERMISSION_REQUIRED",
                    "Requires the TRADE permission of the organization");
        }
        if (!"VERIFIED".equals(membership.organizationStatus())) {
            throw new RfqAccessDeniedException("ORGANIZATION_NOT_VERIFIED", "The organization is not verified");
        }
        if (membership.lockedUntil() != null && membership.lockedUntil().isAfter(clock.instant())) {
            throw new RfqAccessDeniedException("ORGANIZATION_LOCKED", "The organization is locked");
        }
        return membership;
    }
}
