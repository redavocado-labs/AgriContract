package com.agricontract.product.domain.model.vo;

// UC11 (D104): the result of checking one field photo, in the order the checks run.
public enum FieldPhotoOutcome {
    ACCEPTED, PHOTO_GPS_MISSING, PHOTO_TOO_OLD, PHOTO_OUTSIDE_PLOT
}
