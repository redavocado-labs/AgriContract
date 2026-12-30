package com.agricontract.product.application.dto;

import com.agricontract.product.domain.repository.PageQuery;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** listMyProducts query (#747): q on the product name, paging. */
@Data
public class ProductQueryRequest {

    @Size(min = 1, max = 100)
    private String q;

    @Min(0) @Max(10000)
    private Integer page = 0;

    @Min(1) @Max(100)
    private Integer size = 20;

    public PageQuery toPageQuery() {
        return PageQuery.of(page != null ? page : 0, size != null ? size : 20);
    }
}
