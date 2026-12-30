package com.agricontract.product.common.exception;

import com.agricontract.web.error.ApiException;
import org.springframework.http.HttpStatus;

/** 404: no such product image, or it is not READY (still being scanned, or refused). */
public class ProductImageNotFoundException extends ApiException {
    public ProductImageNotFoundException() {
        super(HttpStatus.NOT_FOUND, "PRODUCT_IMAGE_NOT_FOUND", "Product image not found");
    }
}
