package com.agricontract.product.application.dto;

import com.agricontract.product.domain.model.Listing;
import com.agricontract.product.domain.model.vo.ListingStatus;

import java.time.Instant;

/** One row of searchListingsForStaff (StaffListingRow). sellerOrgName: the name stored on the listing (#836). */
public record StaffListingRow(String listingId, String productName, String sellerId, String sellerOrgName,
                              ListingStatus status, boolean suspended, Instant createdAt) {

    public static StaffListingRow from(Listing listing) {
        return new StaffListingRow(listing.getListingId().value(), listing.getProductName(), listing.getSellerId(),
                listing.getSellerOrganization() == null ? null : listing.getSellerOrganization().name(),
                listing.getStatus(), listing.isSuspended(), listing.getCreatedAt());
    }
}
