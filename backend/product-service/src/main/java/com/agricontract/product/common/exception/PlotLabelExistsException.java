package com.agricontract.product.common.exception;

import com.agricontract.web.error.ApiException;
import org.springframework.http.HttpStatus;

/**
 * 409: the seller already has a plot with this household label (D111). Registering never updates a plot; the seller
 * changes it with updatePlot. In a KML import the placemark is listed as rejected with this code instead.
 */
public class PlotLabelExistsException extends ApiException {

    public static final String CODE = "PLOT_LABEL_EXISTS";

    public PlotLabelExistsException(String householdLabel) {
        super(HttpStatus.CONFLICT, CODE, "You already have a plot for household " + householdLabel
                + "; edit it instead of registering it again");
    }
}
