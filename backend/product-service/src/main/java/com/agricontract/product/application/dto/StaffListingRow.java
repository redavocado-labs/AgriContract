package com.agricontract.product.application.dto;

import com.agricontract.product.domain.model.Listing;
import com.agricontract.product.domain.model.vo.ListingStatus;

import java.time.Instant;

/** One row of searchListingsForStaff (StaffListingRow). sellerOrgName stays null until organizations exist (#836). */
public record StaffListingRow(String listingId, String productName, String sellerId, String sellerOrgName,
                              ListingStatus status, boolean suspended, Instant createdAt) {

    public static StaffListingRow from(Listing listing) {
        return new StaffListingRow(listing.getListingId().value(), listing.getProductName(), listing.getSellerId(),
                null, listing.getStatus(), listing.isSuspended(), listing.getCreatedAt());
    }
}
