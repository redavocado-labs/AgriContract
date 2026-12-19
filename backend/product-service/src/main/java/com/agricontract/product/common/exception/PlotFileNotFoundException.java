package com.agricontract.product.common.exception;

import com.agricontract.web.error.ApiException;
import org.springframework.http.HttpStatus;

/** 404: no file with this id belongs to that plot (or to the plot of that review). */
public class PlotFileNotFoundException extends ApiException {
    public PlotFileNotFoundException(String fileId) {
        super(HttpStatus.NOT_FOUND, "PLOT_FILE_NOT_FOUND", "File " + fileId + " not found");
    }
}
