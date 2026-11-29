package com.agricontract.product.domain.model.vo;

import java.time.Instant;

/** What a field photo's EXIF says: where (WGS84) and when it was taken; null when the photo does not say. */
public record PhotoExif(Double latitude, Double longitude, Instant takenAt) {

    public static PhotoExif nothing() {
        return new PhotoExif(null, null, null);
    }

    public boolean hasPosition() {
        return latitude != null && longitude != null;
    }
}
