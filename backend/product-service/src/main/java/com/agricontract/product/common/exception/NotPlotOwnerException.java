package com.agricontract.product.common.exception;

import com.agricontract.web.error.ApiException;
import org.springframework.http.HttpStatus;

/** 403: the plot belongs to another seller (UC10/UC11, owner only). */
public class NotPlotOwnerException extends ApiException {
    public NotPlotOwnerException(String registryEntryId) {
        super(HttpStatus.FORBIDDEN, "NOT_PLOT_OWNER", "Plot " + registryEntryId + " is not one of your plots");
    }
}
