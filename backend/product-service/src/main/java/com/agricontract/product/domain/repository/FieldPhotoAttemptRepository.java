package com.agricontract.product.domain.repository;

import com.agricontract.product.domain.model.vo.FieldPhotoAttempt;
import com.agricontract.product.domain.model.vo.PlotShape;

import java.util.Optional;

/** UC11: every field photo attempt, passed or refused (append-only). */
public interface FieldPhotoAttemptRepository {
    void record(FieldPhotoAttempt attempt);

    /** The plot shape the stored photo {@code fileId} was checked against; empty when no attempt stored that file. */
    Optional<PlotShape> checkedShapeOf(String fileId);
}
