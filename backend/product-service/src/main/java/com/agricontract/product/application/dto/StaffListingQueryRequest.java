package com.agricontract.product.application.dto;

import com.agricontract.product.domain.model.vo.ListingStatus;
import com.agricontract.product.domain.repository.PageQuery;
import com.agricontract.product.domain.repository.StaffListingFilter;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** searchListingsForStaff query (#901). */
@Data
public class StaffListingQueryRequest {

    @Size(min = 1, max = 100)
    private String q;

    private ListingStatus status;

    private Boolean suspended;

    @Min(0) @Max(10000)
    private Integer page = 0;

    @Min(1) @Max(100)
    private Integer size = 20;

    public StaffListingFilter toFilter() {
        return new StaffListingFilter(q, status, suspended);
    }

    public PageQuery toPageQuery() {
        return PageQuery.of(page != null ? page : 0, size != null ? size : 20);
    }
}
