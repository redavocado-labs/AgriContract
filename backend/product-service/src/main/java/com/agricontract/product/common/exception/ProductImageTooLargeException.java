package com.agricontract.product.common.exception;

import com.agricontract.web.error.ApiException;
import org.springframework.http.HttpStatus;

/** 413: the product image is larger than 5 MiB. */
public class ProductImageTooLargeException extends ApiException {
    public ProductImageTooLargeException() {
        super(HttpStatus.PAYLOAD_TOO_LARGE, "FILE_TOO_LARGE", "The image is larger than 5 MiB.");
    }
}
