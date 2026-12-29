package com.agricontract.product.application.usecase;

import com.agricontract.product.application.port.SellerOrganizationPort;
import com.agricontract.product.application.port.SellerOrganizationPort.SellerMembership;
import com.agricontract.product.application.port.UserEligibilityPort;
import com.agricontract.product.common.exception.ActorNotEligibleException;
import com.agricontract.product.domain.model.vo.SellerOrganization;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.Optional;

/**
 * Fail-closed gate (user-service design §3, matrix 21f), before any read or write of a listing command: a
 * user-service outage (503) or an ineligible seller (403) never creates or edits a listing. Replays are gated too,
 * so no write path skips the check.
 * <p>
 * D132 (#836): every way a listing gets on sale (create, update, reopen) also checks the seller's organization. A
 * suspended member, a member of an organization that is not VERIFIED, or a member without TRADE is refused (403); a
 * seller in no organization passes. closeListing does not use this gate: a seller can always stop selling.
 */
@Component
@RequiredArgsConstructor
class SellerTradingGate {

    private final UserEligibilityPort userEligibilityPort;
    private final SellerOrganizationPort organizationPort;
    private final Clock clock;

    /** @return the seller's organization, empty when they are in none */
    Optional<SellerOrganization> assertEligible(String sellerId) {
        boolean eligible = userEligibilityPort.load(sellerId)
                .map(facts -> facts.allowsTradingAt(clock.instant()))
                .orElse(false);
        if (!eligible) {
            throw new ActorNotEligibleException();
        }
        Optional<SellerMembership> membership = organizationPort.membershipOf(sellerId);
        if (membership.isPresent() && !membership.get().mayTrade()) {
            throw new ActorNotEligibleException();
        }
        return membership.map(SellerMembership::organization);
    }
}
