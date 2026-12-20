package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.CategoryDetail;

/** renameCategory (#901 Q4, D157): PENDING or APPROVED; a name equal to another category's, archived ones included, is 409. */
public interface RenameCategoryUseCase {
    CategoryDetail execute(String categoryId, String name);
}
