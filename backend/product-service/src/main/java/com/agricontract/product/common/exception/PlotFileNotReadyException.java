package com.agricontract.product.common.exception;

import com.agricontract.web.error.ApiException;
import org.springframework.http.HttpStatus;

/** 409 FILE_NOT_READY while the file is being scanned, FILE_REJECTED when the scan failed (#901). */
public class PlotFileNotReadyException extends ApiException {
    private PlotFileNotReadyException(String code, String message) {
        super(HttpStatus.CONFLICT, code, message);
    }

    public static PlotFileNotReadyException scanning() {
        return new PlotFileNotReadyException("FILE_NOT_READY", "The file is still being scanned");
    }

    public static PlotFileNotReadyException rejected() {
        return new PlotFileNotReadyException("FILE_REJECTED", "The file failed the virus scan; upload it again");
    }
}
