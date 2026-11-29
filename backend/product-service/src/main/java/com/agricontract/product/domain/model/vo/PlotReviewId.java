package com.agricontract.product.domain.model.vo;

public record PlotReviewId(String value) {
    public PlotReviewId {
        if (value == null || value.isBlank()) throw new IllegalArgumentException("PlotReviewId must not be blank");
    }
}
