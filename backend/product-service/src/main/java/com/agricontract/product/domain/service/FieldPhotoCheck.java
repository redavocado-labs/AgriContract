package com.agricontract.product.domain.service;

import com.agricontract.product.domain.model.vo.FieldPhotoOutcome;
import com.agricontract.product.domain.model.vo.GeometryType;
import com.agricontract.product.domain.model.vo.PhotoExif;
import com.agricontract.product.domain.model.vo.PlotGeometry;

import java.time.Duration;
import java.time.Instant;

/**
 * UC11 (design §2.3c, D104), checked in this order and stopping at the first failure:
 * <ol>
 *   <li>no GPS position → PHOTO_GPS_MISSING</li>
 *   <li>no capture date, or taken more than 7 days before the submission → PHOTO_TOO_OLD</li>
 *   <li>outside the plot → PHOTO_OUTSIDE_PLOT. Inside means: for a POLYGON, inside it or at most 10 m from its edge
 *   (phone GPS error); for a POINT, within the radius of a circle of the declared area, plus 10 m.</li>
 * </ol>
 */
public final class FieldPhotoCheck {

    public static final Duration MAX_AGE = Duration.ofDays(7);
    public static final double TOLERANCE_METERS = 10;

    private FieldPhotoCheck() {
    }

    public static FieldPhotoOutcome check(PlotGeometry plot, PhotoExif exif, Instant now) {
        if (!exif.hasPosition()) {
            return FieldPhotoOutcome.PHOTO_GPS_MISSING;
        }
        if (exif.takenAt() == null || exif.takenAt().isBefore(now.minus(MAX_AGE))) {
            return FieldPhotoOutcome.PHOTO_TOO_OLD;
        }
        return inside(plot, exif.longitude(), exif.latitude())
                ? FieldPhotoOutcome.ACCEPTED : FieldPhotoOutcome.PHOTO_OUTSIDE_PLOT;
    }

    static boolean inside(PlotGeometry plot, double longitude, double latitude) {
        if (plot.type() == GeometryType.POLYGON) {
            return PlotGeometries.metersOutside(plot, longitude, latitude) <= TOLERANCE_METERS;
        }
        double radius = Math.sqrt(plot.areaHectares().doubleValue() * 10_000d / Math.PI);
        return PlotGeometries.distanceMeters(plot, longitude, latitude) <= radius + TOLERANCE_METERS;
    }
}
