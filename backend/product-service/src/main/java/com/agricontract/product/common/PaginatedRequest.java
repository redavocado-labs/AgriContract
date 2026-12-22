package com.agricontract.product.common;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import com.agricontract.product.domain.repository.PageQuery;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
public abstract class PaginatedRequest {

    @Min(0) @Max(10000)
    private Integer page = 0;

    @Min(1) @Max(100)
    private Integer size = 20;

    // #987: no sortBy/sortDirection. The contract has none (its planned `sort` is an enum), and a free field name
    // reached Sort.by: an unknown one answered 500, an internal column was sortable. Unknown parameters are ignored.
    public PageQuery toPageQuery() {
        int p = page != null ? page : 0;
        int s = size != null ? size : 20;
        return PageQuery.of(p, s);
    }
}
