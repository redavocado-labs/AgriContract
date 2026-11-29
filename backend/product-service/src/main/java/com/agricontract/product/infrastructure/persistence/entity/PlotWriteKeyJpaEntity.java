package com.agricontract.product.infrastructure.persistence.entity;

import com.agricontract.product.domain.model.vo.PlotWriteOperation;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

// Idempotency-Key of a successful registerPlot or updatePlot (V12, D113), unique per seller.
@Entity
@Table(name = "plot_write_key")
@Getter @Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PlotWriteKeyJpaEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "seller_id", nullable = false, length = 255, updatable = false)
    private String sellerId;

    @Column(name = "idempotency_key", nullable = false, length = 255, updatable = false)
    private String idempotencyKey;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20, updatable = false)
    private PlotWriteOperation operation;

    @Column(name = "registry_entry_id", length = 255, updatable = false)
    private String registryEntryId;

    @Column(name = "request_fingerprint", nullable = false, length = 64, columnDefinition = "char(64)", updatable = false)
    private String requestFingerprint;

    @Column(name = "response_status", nullable = false, columnDefinition = "smallint", updatable = false)
    private int responseStatus;

    // the answer's JSON body as it was sent
    @Column(name = "response_body", nullable = false, columnDefinition = "mediumtext", updatable = false)
    private String responseBody;

    // UTC
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;
}
