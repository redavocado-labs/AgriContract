package com.agricontract.user.domain.model;

import com.agricontract.user.domain.model.vo.KycDocumentStatus;
import com.agricontract.user.domain.model.vo.KycDocumentType;
import lombok.Getter;

import java.time.Instant;
import java.util.Objects;

/**
 * One KYC document of a profile (#748). documentId is the file-service fileId of the stored bytes. The scan result
 * is written once: the first file.ready / file.failed wins, a later one is ignored. A removed document keeps its row
 * (deletedAt), so its Idempotency-Key is never answered with another file.
 */
@Getter
public class KycDocument {

    public static final int MAX_ACTIVE_PER_PROFILE = 10;

    private final String documentId;
    private final String userId;
    private final KycDocumentType type;
    private final String contentType;
    private final long sizeBytes;
    private final String idempotencyKey;
    private final Instant uploadedAt;
    private KycDocumentStatus status;
    private Instant scannedAt;
    private String failureReason;
    private Instant deletedAt;

    private KycDocument(String documentId, String userId, KycDocumentType type, String contentType, long sizeBytes,
                        String idempotencyKey, Instant uploadedAt, KycDocumentStatus status, Instant scannedAt,
                        String failureReason, Instant deletedAt) {
        this.documentId = Objects.requireNonNull(documentId, "documentId");
        this.userId = Objects.requireNonNull(userId, "userId");
        this.type = Objects.requireNonNull(type, "type");
        this.contentType = Objects.requireNonNull(contentType, "contentType");
        this.sizeBytes = sizeBytes;
        this.idempotencyKey = Objects.requireNonNull(idempotencyKey, "idempotencyKey");
        this.uploadedAt = Objects.requireNonNull(uploadedAt, "uploadedAt");
        this.status = Objects.requireNonNull(status, "status");
        this.scannedAt = scannedAt;
        this.failureReason = failureReason;
        this.deletedAt = deletedAt;
    }

    public static KycDocument uploaded(String documentId, String userId, KycDocumentType type, String contentType,
                                       long sizeBytes, String idempotencyKey, Instant uploadedAt) {
        return new KycDocument(documentId, userId, type, contentType, sizeBytes, idempotencyKey, uploadedAt,
                KycDocumentStatus.PROCESSING, null, null, null);
    }

    public static KycDocument reconstitute(String documentId, String userId, KycDocumentType type, String contentType,
                                           long sizeBytes, String idempotencyKey, Instant uploadedAt,
                                           KycDocumentStatus status, Instant scannedAt, String failureReason,
                                           Instant deletedAt) {
        return new KycDocument(documentId, userId, type, contentType, sizeBytes, idempotencyKey, uploadedAt, status,
                scannedAt, failureReason, deletedAt);
    }

    /** @return false when the document already has a scan result, which is kept */
    public boolean scanned(boolean ready, String failureReason, Instant at) {
        if (status != KycDocumentStatus.PROCESSING) {
            return false;
        }
        this.status = ready ? KycDocumentStatus.READY : KycDocumentStatus.FAILED;
        this.failureReason = ready ? null : failureReason;
        this.scannedAt = Objects.requireNonNull(at, "at");
        return true;
    }

    public void remove(Instant at) {
        if (deletedAt == null) {
            deletedAt = Objects.requireNonNull(at, "at");
        }
    }

    public boolean isRemoved() {
        return deletedAt != null;
    }

    public boolean isReady() {
        return status == KycDocumentStatus.READY;
    }
}
