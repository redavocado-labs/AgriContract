package com.agricontract.product.common.exception;

import com.agricontract.web.error.ApiException;
import org.springframework.http.HttpStatus;

/** 422 PHOTO_GPS_MISSING, PHOTO_TOO_OLD or PHOTO_OUTSIDE_PLOT (UC11, MSG25): recorded, the photo not stored. */
public class FieldPhotoRejectedException extends ApiException {
    public FieldPhotoRejectedException(String code, String message) {
        super(HttpStatus.UNPROCESSABLE_ENTITY, code, message);
    }
}
