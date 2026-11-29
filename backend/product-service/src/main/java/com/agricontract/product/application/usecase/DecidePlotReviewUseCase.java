package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.DecidePlotReviewRequest;
import com.agricontract.product.application.dto.PlotReviewDetail;

/**
 * decidePlotReview (UC12): ACCEPT, CONFIRM_RISK or REQUEST_EVIDENCE with a note. A repeat of the same
 * Idempotency-Key by the same Operator returns the review as it is now and changes nothing.
 */
public interface DecidePlotReviewUseCase {
    PlotReviewDetail execute(String reviewId, String operatorId, String idempotencyKey,
                             DecidePlotReviewRequest request);
}
