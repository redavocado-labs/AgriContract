package com.agricontract.product.application.port;

import com.agricontract.product.domain.model.vo.PhotoExif;

/** UC11: reads a JPEG's EXIF GPS position and DateTimeOriginal (product-service reads it itself, D104). */
public interface PhotoExifReader {

    /** An unreadable file says nothing: PhotoExif.nothing(), so the check refuses it as PHOTO_GPS_MISSING. */
    PhotoExif read(byte[] jpeg);
}
