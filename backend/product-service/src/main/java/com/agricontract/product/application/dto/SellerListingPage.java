package com.agricontract.product.application.dto;

import com.agricontract.product.common.PaginatedResponse;
import com.agricontract.product.domain.model.vo.ListingStatus;
import com.agricontract.product.domain.repository.PageQuery;

import java.util.List;
import java.util.Map;

/**
 * SellerListingPage (supplementary-services-api.yaml, listSellerListings, #901): the usual page plus statusCounts,
 * the seller's listings matching q per status whatever the status filter, so every tab shows its count.
 */
public record SellerListingPage(Map<ListingStatus, Long> statusCounts, List<ListingResponse> content, int page,
                                int size, long totalElements, int totalPages, boolean first, boolean last,
                                boolean empty) {

    public static SellerListingPage of(Map<ListingStatus, Long> statusCounts, PagedResult<ListingResponse> result,
                                       PageQuery page) {
        PaginatedResponse<ListingResponse> p = PaginatedResponse.from(result, page);
        return new SellerListingPage(Map.copyOf(statusCounts), p.content(), p.page(), p.size(), p.totalElements(),
                p.totalPages(), p.first(), p.last(), p.empty());
    }
}
