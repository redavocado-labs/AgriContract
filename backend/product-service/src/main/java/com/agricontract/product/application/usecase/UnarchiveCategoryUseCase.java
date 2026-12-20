package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.CategoryDetail;

/** unarchiveCategory (#901 Q5, D157): ARCHIVED → APPROVED, same id. */
public interface UnarchiveCategoryUseCase {
    CategoryDetail execute(String categoryId);
}
