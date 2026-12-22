package com.agricontract.product.domain.model.vo;

import java.util.Objects;

/**
 * The organization a listing belongs to (D132), copied from user-service when the listing is created. name may be
 * null when user-service did not give one.
 */
public record SellerOrganization(String organizationId, String name) {
    public SellerOrganization {
        Objects.requireNonNull(organizationId, "organizationId");
    }
}
