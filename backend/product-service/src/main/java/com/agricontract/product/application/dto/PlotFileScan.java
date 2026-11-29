package com.agricontract.product.application.dto;

import java.util.UUID;

/** file.ready (ready = true) or file.failed for one file, as consumed. */
public record PlotFileScan(UUID eventId, String eventType, String fileId, boolean ready, String failureReason) {
}
