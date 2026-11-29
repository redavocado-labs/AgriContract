package com.agricontract.product.common.exception;

import com.agricontract.web.error.ApiException;
import org.springframework.http.HttpStatus;

/**
 * 404: no live plot with this id belongs to the caller. Another seller's plot, an unknown id and a deleted plot get
 * the same answer, so the response does not reveal which plots exist (updatePlot, deletePlot).
 */
public class PlotNotFoundException extends ApiException {
    public PlotNotFoundException(String registryEntryId) {
        super(HttpStatus.NOT_FOUND, "PLOT_NOT_FOUND", "Plot " + registryEntryId + " not found");
    }
}
