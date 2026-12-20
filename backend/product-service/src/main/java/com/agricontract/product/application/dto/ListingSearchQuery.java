package com.agricontract.product.application.dto;

import com.agricontract.product.domain.repository.ListingSearchFilter;
import com.agricontract.product.domain.repository.PageQuery;

import java.util.Objects;

/**
 * @param minSellerScore null = no reputation filter
 * @param viewer         null = anonymous search
 * @param filter         the database filters and sort (#901)
 */
public record ListingSearchQuery(PageQuery page, Integer minSellerScore, ReputationViewer viewer,
                                 ListingSearchFilter filter) {

    public ListingSearchQuery(PageQuery page, Integer minSellerScore, ReputationViewer viewer) {
        this(page, minSellerScore, viewer, ListingSearchFilter.NONE);
    }

    public ListingSearchQuery {
        Objects.requireNonNull(page, "page");
        if (filter == null) {
            filter = ListingSearchFilter.NONE;
        }
    }
}
