package com.agricontract.product.infrastructure.persistence.entity;

import com.agricontract.product.domain.model.vo.PlotFileKind;
import com.agricontract.product.domain.model.vo.PlotFileStatus;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "plot_file")
@Getter @Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PlotFileJpaEntity {

    @Id
    @Column(name = "file_id", nullable = false, length = 36, columnDefinition = "char(36)")
    private String fileId;

    @Column(name = "registry_entry_id", nullable = false, updatable = false, length = 255)
    private String registryEntryId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 30)
    private PlotFileKind kind;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PlotFileStatus status;

    @Column(name = "uploaded_by", nullable = false, updatable = false, length = 255)
    private String uploadedBy;

    @Column(name = "idempotency_key", nullable = false, updatable = false, length = 255)
    private String idempotencyKey;

    @Column(name = "content_type", nullable = false, updatable = false, length = 100)
    private String contentType;

    @Column(name = "file_size", nullable = false, updatable = false)
    private long fileSize;

    // UTC
    @Column(name = "uploaded_at", nullable = false, updatable = false)
    private LocalDateTime uploadedAt;

    // UTC
    @Column(name = "scanned_at")
    private LocalDateTime scannedAt;

    @Column(name = "failure_reason", length = 500)
    private String failureReason;
}
