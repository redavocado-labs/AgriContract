package com.agricontract.product.domain.model.vo;

public enum PlotReviewReason {
    // PROVINCE_MISMATCH (D107): the coordinates touch no part of the declared province, raised by the #141 check
    OVERLAP, DUPLICATE, FOREST_RISK, PROVINCE_MISMATCH
}
