package com.agricontract.product.infrastructure.file;

import com.agricontract.product.domain.model.vo.PhotoExif;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** EXIF of the real JPEG fixtures (src/test/resources/field-photos, generate.py), as UC11 reads it (#724). */
class MetadataExtractorPhotoExifReaderTest {

    private final MetadataExtractorPhotoExifReader reader = new MetadataExtractorPhotoExifReader();

    static byte[] fixture(String name) throws IOException {
        try (InputStream in = MetadataExtractorPhotoExifReaderTest.class.getResourceAsStream("/field-photos/" + name)) {
            return in.readAllBytes();
        }
    }

    @Test
    void gpsAndDateTimeOriginal_areRead_aDateWithoutZoneIsVietnamTime() throws IOException {
        PhotoExif exif = reader.read(fixture("inside-polygon.jpg"));

        assertThat(exif.latitude()).isCloseTo(12.7006, within(1e-6));
        assertThat(exif.longitude()).isCloseTo(108.1006, within(1e-6));
        // 2026:11:27 09:00:00 with no offset = 09:00 in Vietnam = 02:00Z
        assertThat(exif.takenAt()).isEqualTo(Instant.parse("2026-11-27T02:00:00Z"));
    }

    @Test
    void aPhotoWithoutGps_hasNoPosition_butKeepsItsDate() throws IOException {
        PhotoExif exif = reader.read(fixture("no-gps.jpg"));

        assertThat(exif.hasPosition()).isFalse();
        assertThat(exif.takenAt()).isNotNull();
    }

    @Test
    void aPhotoWithoutDateTimeOriginal_hasNoDate() throws IOException {
        assertThat(reader.read(fixture("no-date.jpg")).takenAt()).isNull();
    }

    @Test
    void notAJpeg_saysNothing() {
        assertThat(reader.read("not an image".getBytes())).isEqualTo(PhotoExif.nothing());
    }

    // metadata-extractor's generic reader would take the GPS and date from this PNG's eXIf chunk; JPEG only here
    @Test
    void aPngWithExif_saysNothing() throws IOException {
        byte[] png;
        try (var in = getClass().getResourceAsStream("/field-photos/inside-polygon-png.png")) {
            png = in.readAllBytes();
        }

        PhotoExif exif = reader.read(png);

        assertThat(exif.latitude()).isNull();
        assertThat(exif.longitude()).isNull();
        assertThat(exif.takenAt()).isNull();
    }
}
