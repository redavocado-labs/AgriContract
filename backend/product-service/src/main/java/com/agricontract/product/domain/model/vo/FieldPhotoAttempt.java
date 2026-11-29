package com.agricontract.product.domain.model.vo;

import java.time.Instant;

/**
 * One field photo sent for a plot, passed or refused, kept with what was read from it (UC11).
 *
 * @param shape the plot shape the photo was checked against (D113)
 */
public record FieldPhotoAttempt(RegistryEntryId registryEntryId, String sellerId, Instant submittedAt, PhotoExif exif,
                                PlotShape shape, FieldPhotoOutcome outcome, String fileId) {
}
