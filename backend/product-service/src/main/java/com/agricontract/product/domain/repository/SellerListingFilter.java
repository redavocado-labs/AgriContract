package com.agricontract.product.domain.repository;

import com.agricontract.product.domain.model.vo.ListingStatus;

/**
 * listSellerListings filters (#901), each optional: the product name contains {@code nameContains}
 * (case-insensitive, % and _ literal) and the listing is at {@code status}. Newest created first unless
 * {@code oldestFirst}.
 */
public record SellerListingFilter(String nameContains, ListingStatus status, boolean oldestFirst) {

    public SellerListingFilter {
        nameContains = nameContains == null || nameContains.isBlank() ? null : nameContains.strip();
    }
}
