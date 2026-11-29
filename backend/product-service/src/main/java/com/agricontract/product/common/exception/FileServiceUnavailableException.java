package com.agricontract.product.common.exception;

import com.agricontract.web.error.ApiException;
import org.springframework.http.HttpStatus;

/** 503: file-service did not store the file; nothing was recorded, retry with the same Idempotency-Key. */
public class FileServiceUnavailableException extends ApiException {
    public FileServiceUnavailableException() {
        super(HttpStatus.SERVICE_UNAVAILABLE, "FILE_SERVICE_UNAVAILABLE", "The file store is unavailable; try again with the same Idempotency-Key.");
    }
}
