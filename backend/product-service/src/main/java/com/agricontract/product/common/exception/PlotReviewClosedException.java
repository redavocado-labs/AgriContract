package com.agricontract.product.common.exception;

import com.agricontract.web.error.ApiException;
import org.springframework.http.HttpStatus;

/** 409: the review is ACCEPTED or RISK_CONFIRMED and takes no further decision (UC12, D104). */
public class PlotReviewClosedException extends ApiException {
    public PlotReviewClosedException(String reviewId, String status) {
        super(HttpStatus.CONFLICT, "PLOT_REVIEW_CLOSED", "Plot review " + reviewId + " is already " + status);
    }
}
