package com.agricontract.product.common.exception;

import com.agricontract.web.error.ApiException;
import org.springframework.http.HttpStatus;

/** 400: a plot file upload the contract refuses (header, type, length). */
public class PlotFileInvalidException extends ApiException {
    public PlotFileInvalidException(String message) {
        super(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", message);
    }
}
