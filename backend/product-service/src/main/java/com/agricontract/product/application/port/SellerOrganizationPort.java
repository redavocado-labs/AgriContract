package com.agricontract.product.application.port;

import com.agricontract.product.domain.model.vo.SellerOrganization;

import java.util.Optional;

// Reads user-service getOrganizationMembershipInternal (D132). Empty = the user is in no organization. Any other
// failure throws UserServiceUnavailableException.
public interface SellerOrganizationPort {
    Optional<SellerOrganization> organizationOf(String userId);
}
