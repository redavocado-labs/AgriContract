package com.agricontract.product.domain.repository;

import com.agricontract.product.domain.model.vo.ListingStatus;

/**
 * searchListingsForStaff filters (#901). Each null means no filter.
 *
 * @param contains  case-insensitive substring of the product name, listing id or seller id; % and _ match themselves
 * @param suspended true for suspended only, false for not suspended only
 */
public record StaffListingFilter(String contains, ListingStatus status, Boolean suspended) {
}
