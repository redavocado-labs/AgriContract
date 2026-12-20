package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.CategoryDetail;

/** archiveCategory (#901 Q5, D157): APPROVED → ARCHIVED. */
public interface ArchiveCategoryUseCase {
    CategoryDetail execute(String categoryId);
}
