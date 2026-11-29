package com.agricontract.product.common.exception;

import com.agricontract.web.error.ApiException;
import org.springframework.http.HttpStatus;

/**
 * 409: the plot has an open UC12 review (OPEN or NEEDS_EVIDENCE), so it can be neither edited (D111) nor deleted
 * (D113). The seller waits for the Operator's decision or sends the evidence asked for.
 */
public class PlotUnderReviewException extends ApiException {
    public PlotUnderReviewException(String registryEntryId) {
        super(HttpStatus.CONFLICT, "PLOT_UNDER_REVIEW", "Plot " + registryEntryId
                + " is under review; wait for the Operator's decision or send the evidence asked for");
    }
}
