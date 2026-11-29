package com.agricontract.product.domain.repository;

import java.util.Optional;
import java.util.UUID;

/**
 * Durable record of consumed file.ready / file.failed events, with their result: the dedup of redeliveries, and the
 * scan result of a file whose upload has not recorded it on its plot yet.
 */
public interface ProcessedFileEventRepository {

    /** A recorded scan result of one file. */
    record RecordedScan(boolean ready, String failureReason) {
    }

    /**
     * Records the event in the caller's transaction.
     *
     * @param failureReason file.failed's reason; null for file.ready
     * @return false when it was already recorded (a redelivery), so the caller skips it
     */
    boolean record(UUID eventId, String eventType, String fileId, String failureReason);

    /**
     * The scan result recorded for this file, if any, read with a lock in the caller's transaction so a concurrent
     * event for the same file is either seen here or sees the file recorded.
     */
    Optional<RecordedScan> lockScanOf(String fileId);
}
