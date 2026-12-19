package com.agricontract.user.infrastructure.persistence.entity;

import com.agricontract.user.domain.model.vo.KycDocumentStatus;
import com.agricontract.user.domain.model.vo.KycDocumentType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "kyc_document")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class KycDocumentJpaEntity {

    @Id
    @Column(name = "document_id", nullable = false, length = 36, columnDefinition = "CHAR(36)")
    private String documentId;

    @Column(name = "user_id", nullable = false, length = 255)
    private String userId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private KycDocumentType type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private KycDocumentStatus status;

    @Column(name = "content_type", nullable = false, length = 100)
    private String contentType;

    @Column(name = "size_bytes", nullable = false)
    private long sizeBytes;

    @Column(name = "idempotency_key", nullable = false, length = 255)
    private String idempotencyKey;

    @Column(name = "uploaded_at", nullable = false)
    private Instant uploadedAt;

    @Column(name = "scanned_at")
    private Instant scannedAt;

    @Column(name = "failure_reason", length = 500)
    private String failureReason;

    @Column(name = "deleted_at")
    private Instant deletedAt;
}
