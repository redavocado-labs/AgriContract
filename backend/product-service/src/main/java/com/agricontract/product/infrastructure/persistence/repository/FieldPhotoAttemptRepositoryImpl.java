package com.agricontract.product.infrastructure.persistence.repository;

import com.agricontract.product.domain.model.vo.FieldPhotoAttempt;
import com.agricontract.product.domain.repository.FieldPhotoAttemptRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

@Repository
@RequiredArgsConstructor
public class FieldPhotoAttemptRepositoryImpl implements FieldPhotoAttemptRepository {

    private final JdbcTemplate jdbcTemplate;

    @Override
    public void record(FieldPhotoAttempt attempt) {
        jdbcTemplate.update("INSERT INTO plot_field_photo_attempt (registry_entry_id, seller_id, submitted_at, latitude, "
                        + "longitude, taken_at, outcome, file_id) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                attempt.registryEntryId().value(), attempt.sellerId(), utc(attempt.submittedAt()),
                degrees(attempt.exif().latitude()), degrees(attempt.exif().longitude()),
                utc(attempt.exif().takenAt()), attempt.outcome().name(), attempt.fileId());
    }

    private static BigDecimal degrees(Double value) {
        return value == null ? null : BigDecimal.valueOf(value).setScale(6, RoundingMode.HALF_UP);
    }

    private static Timestamp utc(Instant instant) {
        return instant == null ? null : Timestamp.valueOf(LocalDateTime.ofInstant(instant, ZoneOffset.UTC));
    }
}
