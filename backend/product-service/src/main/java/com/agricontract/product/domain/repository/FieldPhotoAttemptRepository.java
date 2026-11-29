package com.agricontract.product.domain.repository;

import com.agricontract.product.domain.model.vo.FieldPhotoAttempt;

/** UC11: every field photo attempt, passed or refused (append-only). */
public interface FieldPhotoAttemptRepository {
    void record(FieldPhotoAttempt attempt);
}
