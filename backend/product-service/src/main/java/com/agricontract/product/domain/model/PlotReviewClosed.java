package com.agricontract.product.domain.model;

import com.agricontract.product.domain.model.vo.PlotReviewStatus;
import lombok.Getter;

/** A decision on a review that is already ACCEPTED or RISK_CONFIRMED. */
@Getter
public class PlotReviewClosed extends RuntimeException {

    private final String reviewId;
    private final PlotReviewStatus status;

    public PlotReviewClosed(String reviewId, PlotReviewStatus status) {
        super("Plot review " + reviewId + " is already " + status);
        this.reviewId = reviewId;
        this.status = status;
    }
}
