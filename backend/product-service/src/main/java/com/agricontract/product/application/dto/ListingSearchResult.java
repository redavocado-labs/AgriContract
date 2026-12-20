package com.agricontract.product.application.dto;

import com.agricontract.product.domain.repository.ListingFacets;

/**
 * {@code page.totalElements} counts ACTIVE listings before the reputation filter: the filter runs on the page that
 * was read, so a filtered page can hold fewer than {@code size} items.
 *
 * @param facets searchListings only (#901); null elsewhere
 */
public record ListingSearchResult(PagedResult<ListingSearchItem> page, ReputationStatus reputationStatus,
                                  ListingFacets facets) {

    public ListingSearchResult(PagedResult<ListingSearchItem> page, ReputationStatus reputationStatus) {
        this(page, reputationStatus, null);
    }

    public ListingSearchResult withFacets(ListingFacets facets) {
        return new ListingSearchResult(page, reputationStatus, facets);
    }
}
