package com.agricontract.product.application.dto;

import com.agricontract.product.common.PaginatedResponse;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonUnwrapped;

/**
 * The existing page shape plus {@code reputationStatus}, so a client can tell when the reputation filter degraded,
 * and {@code facets} on searchListings (#901); listSavedListings leaves facets out.
 */
public record ListingSearchResponse(@JsonUnwrapped PaginatedResponse<ListingSearchItem> page,
                                    ReputationStatus reputationStatus,
                                    @JsonInclude(JsonInclude.Include.NON_NULL) ListingFacetsResponse facets) {

    public ListingSearchResponse(PaginatedResponse<ListingSearchItem> page, ReputationStatus reputationStatus) {
        this(page, reputationStatus, null);
    }
}
