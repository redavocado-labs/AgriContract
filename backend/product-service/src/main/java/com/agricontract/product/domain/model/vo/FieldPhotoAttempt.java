package com.agricontract.product.domain.model.vo;

import java.time.Instant;

/** One field photo sent for a plot, passed or refused, kept with what was read from it (UC11). */
public record FieldPhotoAttempt(RegistryEntryId registryEntryId, String sellerId, Instant submittedAt, PhotoExif exif,
                                FieldPhotoOutcome outcome, String fileId) {
}
