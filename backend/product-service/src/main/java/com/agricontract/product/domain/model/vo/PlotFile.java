package com.agricontract.product.domain.model.vo;

import java.time.Instant;

/** One file a seller sent for a plot, kept for the plot's history whatever its scan result (UC10, D104). */
public record PlotFile(String fileId, RegistryEntryId registryEntryId, PlotFileKind kind, PlotFileStatus status,
                       String uploadedBy, String idempotencyKey, String contentType, long fileSize,
                       Instant uploadedAt, Instant scannedAt, String failureReason) {

    public PlotFile scanned(boolean ready, String reason, Instant at) {
        return new PlotFile(fileId, registryEntryId, kind, ready ? PlotFileStatus.READY : PlotFileStatus.FAILED,
                uploadedBy, idempotencyKey, contentType, fileSize, uploadedAt, at, ready ? null : reason);
    }
}
