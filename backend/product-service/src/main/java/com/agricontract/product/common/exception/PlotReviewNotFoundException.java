package com.agricontract.product.common.exception;

import com.agricontract.web.error.ApiException;
import org.springframework.http.HttpStatus;

public class PlotReviewNotFoundException extends ApiException {
    public PlotReviewNotFoundException(String reviewId) {
        super(HttpStatus.NOT_FOUND, "PLOT_REVIEW_NOT_FOUND", "Plot review " + reviewId + " not found");
    }
}
