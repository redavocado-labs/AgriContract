package com.agricontract.product.application.usecase;

import com.agricontract.product.application.port.SellerOrganizationPort;
import com.agricontract.product.application.port.SellerOrganizationPort.SellerMembership;
import com.agricontract.product.common.exception.NotProductOwnerException;
import com.agricontract.product.domain.model.Product;
import com.agricontract.product.domain.model.vo.SellerOrganization;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * Who may write a product (product design §8c; D132, D169). A member acts for their organization and needs TRADE there;
 * a seller in no organization owns products through their own account. Fails closed: a user-service outage is 503.
 */
@Component
@RequiredArgsConstructor
class ProductOwnership {

    private final SellerOrganizationPort organizationPort;

    /** @return the organization a new product of this seller belongs to, null when they are in none */
    String organizationForNewProduct(String sellerId) {
        return tradingOrganizationOf(sellerId);
    }

    /** @return the organization this seller acts for, null when they are in none */
    String requireOwner(Product product, String sellerId) {
        if (!product.hasOwner()) {
            throw new NotProductOwnerException();
        }
        // read for an account-owned product too: like a listing, a member without TRADE cannot change it
        String organizationId = tradingOrganizationOf(sellerId);
        if (!product.isOwnedBy(organizationId, sellerId)) {
            throw new NotProductOwnerException();
        }
        return organizationId;
    }

    private String tradingOrganizationOf(String sellerId) {
        Optional<SellerMembership> membership = organizationPort.membershipOf(sellerId);
        if (membership.isPresent() && !membership.get().mayTrade()) {
            throw new NotProductOwnerException();
        }
        return membership.map(SellerMembership::organization).map(SellerOrganization::organizationId).orElse(null);
    }
}
