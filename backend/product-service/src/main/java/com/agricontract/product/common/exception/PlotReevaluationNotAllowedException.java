package com.agricontract.product.common.exception;

import com.agricontract.web.error.ApiException;
import org.springframework.http.HttpStatus;

/** 409: a field photo is only for a HIGH_RISK or INCONCLUSIVE plot (UC11). */
public class PlotReevaluationNotAllowedException extends ApiException {
    public PlotReevaluationNotAllowedException(String registryEntryId) {
        super(HttpStatus.CONFLICT, "PLOT_REEVALUATION_NOT_ALLOWED", "Plot " + registryEntryId + " is not HIGH_RISK or INCONCLUSIVE");
    }
}
