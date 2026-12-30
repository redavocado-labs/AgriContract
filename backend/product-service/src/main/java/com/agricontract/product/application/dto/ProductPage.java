package com.agricontract.product.application.dto;

import com.agricontract.product.domain.repository.PageQuery;

import java.util.List;

/** listMyProducts response (#747): exactly content, page, size, totalElements, totalPages. */
public record ProductPage(List<ProductResponse> content, int page, int size, long totalElements, int totalPages) {

    public static ProductPage of(List<ProductResponse> content, long totalElements, PageQuery query) {
        return new ProductPage(content, query.page(), query.size(), totalElements,
                (int) Math.ceil((double) totalElements / query.size()));
    }
}
