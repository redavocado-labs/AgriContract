package com.agricontract.product.common.exception;

import com.agricontract.web.error.ApiException;
import org.springframework.http.HttpStatus;

/** user-service answered, but the user has not confirmed their email yet (user-service design §4.3). */
public class EmailNotVerifiedException extends ApiException {
    public EmailNotVerifiedException() {
        super(HttpStatus.CONFLICT, "EMAIL_NOT_VERIFIED", "Email is not verified, verify it first");
    }
}
