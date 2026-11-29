package com.agricontract.product.infrastructure.file;

import com.agricontract.product.application.port.PhotoExifReader;
import com.agricontract.product.domain.model.vo.PhotoExif;
import com.drew.imaging.jpeg.JpegMetadataReader;
import com.drew.lang.GeoLocation;
import com.drew.metadata.Metadata;
import com.drew.metadata.exif.ExifSubIFDDirectory;
import com.drew.metadata.exif.GpsDirectory;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.time.Instant;
import java.util.Date;
import java.util.TimeZone;

/**
 * EXIF through metadata-extractor. DateTimeOriginal uses the photo's OffsetTimeOriginal when it has one; a date
 * without a zone, as most phones write it, is Vietnam time (design §2.3c).
 */
@Slf4j
@Component
public class MetadataExtractorPhotoExifReader implements PhotoExifReader {

    private static final TimeZone VIETNAM = TimeZone.getTimeZone("Asia/Ho_Chi_Minh");

    @Override
    public PhotoExif read(byte[] jpeg) {
        Metadata metadata;
        try {
            // JPEG only: another format (PNG, HEIC, TIFF...) is unreadable here, never a source of GPS or date
            metadata = JpegMetadataReader.readMetadata(new ByteArrayInputStream(jpeg));
        } catch (Exception e) {
            log.info("event=field_photo_unreadable reason={}", e.getClass().getSimpleName());
            return PhotoExif.nothing();
        }
        GpsDirectory gps = metadata.getFirstDirectoryOfType(GpsDirectory.class);
        GeoLocation location = gps == null ? null : gps.getGeoLocation();
        ExifSubIFDDirectory exif = metadata.getFirstDirectoryOfType(ExifSubIFDDirectory.class);
        Date taken = exif == null ? null : exif.getDateOriginal(VIETNAM);
        Instant takenAt = taken == null ? null : taken.toInstant();
        if (location == null || location.isZero()) {
            return new PhotoExif(null, null, takenAt);
        }
        return new PhotoExif(location.getLatitude(), location.getLongitude(), takenAt);
    }
}
