package com.agricontract.contract.domain.repository;

import java.time.Instant;

/** contact_access_log (V42): who read whose contact details on which contract. Append-only, ids only. */
public interface ContactAccessLogRepository {
    void append(String contractId, String readerUserId, String subjectUserId, Instant readAt);
}
