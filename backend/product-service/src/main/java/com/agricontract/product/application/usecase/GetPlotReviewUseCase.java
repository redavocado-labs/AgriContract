package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.PlotReviewDetail;

/** getPlotReview (UC12): one review with both plots and the seller's evidence. */
public interface GetPlotReviewUseCase {
    PlotReviewDetail execute(String reviewId);
}
