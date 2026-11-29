package com.agricontract.product.common.exception;

import com.agricontract.web.error.ApiException;
import org.springframework.http.HttpStatus;

/** 413: the plot file is larger than 10 MiB. */
public class PlotFileTooLargeException extends ApiException {
    public PlotFileTooLargeException() {
        super(HttpStatus.PAYLOAD_TOO_LARGE, "FILE_TOO_LARGE", "The file is larger than 10 MiB.");
    }
}
