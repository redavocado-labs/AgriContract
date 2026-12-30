package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.ProductPage;
import com.agricontract.product.domain.repository.PageQuery;

public interface ListMyProductsUseCase {
    /** @param nameContains null = any name */
    ProductPage execute(String sellerId, String nameContains, PageQuery page);
}
