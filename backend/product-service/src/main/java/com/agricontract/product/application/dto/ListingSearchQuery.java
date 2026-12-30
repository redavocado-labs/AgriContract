package com.agricontract.product.application.dto;

import com.agricontract.product.domain.repository.ListingSearchFilter;
import com.agricontract.product.domain.repository.PageQuery;

import java.util.Objects;

/**
 * @param minSellerScore null = no reputation filter
 * @param caller         null = anonymous search
 * @param filter         the database filters and sort (#901)
 */
public record ListingSearchQuery(PageQuery page, Integer minSellerScore, ListingCaller caller,
                                 ListingSearchFilter filter) {

    public ListingSearchQuery(PageQuery page, Integer minSellerScore, ListingCaller caller) {
        this(page, minSellerScore, caller, ListingSearchFilter.NONE);
    }

    public ListingSearchQuery {
        Objects.requireNonNull(page, "page");
        if (filter == null) {
            filter = ListingSearchFilter.NONE;
        }
    }
}
