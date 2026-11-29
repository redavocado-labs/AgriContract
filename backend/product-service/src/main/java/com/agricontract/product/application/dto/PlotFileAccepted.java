package com.agricontract.product.application.dto;

/** Contract PlotFileAccepted: the stored file and file-service's status (PROCESSING, READY, FAILED). */
public record PlotFileAccepted(String registryEntryId, String fileId, String status) {
}
