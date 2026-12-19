package com.agricontract.user.domain.repository;

import java.util.Optional;

/**
 * Every consumed file.ready / file.failed, keyed by the envelope eventId: the durable dedup, and the scan result of a
 * file file-service scanned before the upload recorded it as a KYC document (the scan can finish between
 * file-service's answer and the insert). Events of other services' files are kept too: they cannot be told apart
 * when they arrive.
 */
public interface ProcessedFileEventRepository {

    // false when this eventId was already recorded. Caller's transaction.
    boolean record(String eventId, String eventType, String fileId, String failureReason);

    // The first recorded result of this file, read with a lock. Caller's transaction.
    Optional<RecordedScan> lockScanOf(String fileId);

    record RecordedScan(boolean ready, String failureReason) {
    }
}
