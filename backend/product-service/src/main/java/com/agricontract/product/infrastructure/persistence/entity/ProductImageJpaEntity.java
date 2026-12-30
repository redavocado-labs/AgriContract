package com.agricontract.product.infrastructure.persistence.entity;

import com.agricontract.product.domain.model.vo.ProductImageStatus;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

// An image a seller uploaded for their products (V24, #839).
@Entity
@Table(name = "product_image")
@Getter @Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProductImageJpaEntity {

    @Id
    @Column(name = "image_id", nullable = false, length = 36, columnDefinition = "char(36)")
    private String imageId;

    @Column(name = "file_id", nullable = false, updatable = false, length = 36, columnDefinition = "char(36)")
    private String fileId;

    @Column(name = "seller_organization_id", updatable = false, length = 36)
    private String sellerOrganizationId;

    @Column(name = "uploaded_by", nullable = false, updatable = false, length = 255)
    private String uploadedBy;

    @Column(name = "idempotency_key", nullable = false, updatable = false, length = 36, columnDefinition = "char(36)")
    private String idempotencyKey;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ProductImageStatus status;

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
