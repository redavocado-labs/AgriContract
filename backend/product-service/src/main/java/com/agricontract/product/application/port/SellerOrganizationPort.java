package com.agricontract.product.application.port;

import com.agricontract.product.domain.model.vo.SellerOrganization;

import java.util.Objects;
import java.util.Optional;

// Reads user-service getOrganizationMembershipInternal (D132). Empty = the user is in no organization. Any other
// failure throws UserServiceUnavailableException.
public interface SellerOrganizationPort {

    Optional<SellerMembership> membershipOf(String userId);

    default Optional<SellerOrganization> organizationOf(String userId) {
        return membershipOf(userId).map(SellerMembership::organization);
    }

    /** The member's organization, whether the member is suspended (design §10.5) and the organization's status. */
    record SellerMembership(SellerOrganization organization, boolean suspended, String organizationStatus) {
        public SellerMembership {
            Objects.requireNonNull(organization, "organization");
            Objects.requireNonNull(organizationStatus, "organizationStatus");
        }

        /** A suspended member, or a member of an organization that is not VERIFIED, acts for no one. */
        public boolean inGoodStanding() {
            return !suspended && "VERIFIED".equals(organizationStatus);
        }
    }
}
