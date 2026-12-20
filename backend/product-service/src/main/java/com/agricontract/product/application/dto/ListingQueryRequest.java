package com.agricontract.product.application.dto;

import com.agricontract.product.domain.model.vo.ListingStatus;
import com.agricontract.product.domain.repository.PageQuery;
import com.agricontract.product.domain.repository.SellerListingFilter;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** listSellerListings query (#901): q on the product name, status, sort NEWEST (default) or OLDEST, paging. */
@Data
public class ListingQueryRequest {

    public enum Sort { NEWEST, OLDEST }

    @Size(min = 1, max = 100)
    private String q;

    private ListingStatus status;

    private Sort sort = Sort.NEWEST;

    @Min(0) @Max(10000)
    private Integer page = 0;

    @Min(1) @Max(100)
    private Integer size = 20;

    public SellerListingFilter toFilter() {
        return new SellerListingFilter(q, status, sort == Sort.OLDEST);
    }

    public PageQuery toPageQuery() {
        return PageQuery.of(page != null ? page : 0, size != null ? size : 20);
    }
}
