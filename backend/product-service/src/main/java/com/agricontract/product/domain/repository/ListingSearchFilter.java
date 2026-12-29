package com.agricontract.product.domain.repository;

import com.agricontract.product.domain.model.vo.CoffeeType;
import com.agricontract.product.domain.model.vo.Province;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * searchListings filters (#901), all applied in the database on the listings a buyer can reserve from now. Each null
 * (false for verifiedPlotsOnly) means no filter.
 *
 * @param contains          case-insensitive substring of the product name, region text or seller organization name; % and _
 *                          match themselves
 * @param province          at least one plot of the listing declares it
 * @param availableBy       the estimated availability date is on or before it, or the listing has none
 * @param verifiedPlotsOnly the listing has plots and every one is LOW_RISK or verified by field photo
 * @param sellerOrganizationId the organization stored on the listing (D132)
 */
public record ListingSearchFilter(String contains, Province province, CoffeeType coffeeType, BigDecimal minPrice,
                                  BigDecimal maxPrice, BigDecimal minQuantityKg, LocalDate availableBy,
                                  boolean verifiedPlotsOnly, String sellerId, String sellerOrganizationId, Sort sort) {

    public static final ListingSearchFilter NONE =
            new ListingSearchFilter(null, null, null, null, null, null, null, false, null, null,
                    Sort.NEWEST);

    public enum Sort {
        NEWEST,
        PRICE_ASC,
        PRICE_DESC
    }

    public ListingSearchFilter {
        if (sort == null) {
            sort = Sort.NEWEST;
        }
    }
}
