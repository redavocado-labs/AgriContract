package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.CategoryPage;
import com.agricontract.product.domain.model.vo.CategoryStatus;
import com.agricontract.product.domain.repository.PageQuery;

public interface ListCategoriesForReviewUseCase {
    /** status null = every status; q null = any name. */
    CategoryPage execute(CategoryStatus status, String q, PageQuery page);
}
