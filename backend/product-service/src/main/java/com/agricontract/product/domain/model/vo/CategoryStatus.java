package com.agricontract.product.domain.model.vo;

public enum CategoryStatus {
    PENDING,
    APPROVED,
    REJECTED,
    // CategoryDetail.status / listCategoriesForReview (#901). Planned: archiveCategory is not built yet, so no category
    // reaches it; the filter accepts it and answers an empty page.
    ARCHIVED
}
