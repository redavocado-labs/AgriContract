package com.agricontract.product.common.exception;

import com.agricontract.web.error.ApiException;
import org.springframework.http.HttpStatus;

// Product design §8c: creating or changing a product needs TRADE in the organization that owns it.
public class NotProductOwnerException extends ApiException {
    public NotProductOwnerException() {
        super(HttpStatus.FORBIDDEN, "NOT_PRODUCT_OWNER",
                "Only a member with the TRADE permission in the organization that owns this product can do this");
    }
}
