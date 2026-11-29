package com.agricontract.product.common.exception;

import com.agricontract.web.error.ApiException;
import org.springframework.http.HttpStatus;

/**
 * 400: no placemark of a KML could be registered. An error is an ErrorEnvelope (D32), so the reasons per placemark
 * travel in its message. Nothing is stored, the Idempotency-Key included (D113).
 */
public class NoPlacemarkImportedException extends ApiException {
    public NoPlacemarkImportedException(String reasons) {
        super(HttpStatus.BAD_REQUEST, "NO_PLACEMARK_IMPORTED", reasons.isEmpty()
                ? "No placemark could be imported" : "No placemark could be imported. " + reasons);
    }
}
