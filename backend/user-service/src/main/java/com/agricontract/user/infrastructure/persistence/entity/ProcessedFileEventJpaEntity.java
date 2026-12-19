package com.agricontract.user.infrastructure.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Entity
@Table(name = "processed_file_events")
@Getter
@NoArgsConstructor
@AllArgsConstructor
public class ProcessedFileEventJpaEntity {

    @Id
    @Column(name = "event_id", nullable = false, length = 36)
    private String eventId;

    @Column(name = "event_type", nullable = false, length = 20)
    private String eventType;

    @Column(name = "file_id", nullable = false, length = 36, columnDefinition = "CHAR(36)")
    private String fileId;

    @Column(name = "failure_reason", length = 500)
    private String failureReason;

    @Column(name = "processed_at", nullable = false)
    private Instant processedAt;
}
