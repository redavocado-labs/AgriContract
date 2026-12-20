package com.agricontract.product.application.dto;

import com.agricontract.product.domain.repository.PageQuery;

import java.util.List;

/** searchListingsForStaff response (#901): exactly content, page, size, totalElements, totalPages. */
public record StaffListingPage(List<StaffListingRow> content, int page, int size, long totalElements,
                               int totalPages) {

    public static StaffListingPage of(PagedResult<StaffListingRow> result, PageQuery query) {
        return new StaffListingPage(result.content(), query.page(), query.size(), result.totalElements(),
                result.totalPages());
    }
}
