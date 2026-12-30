package com.agricontract.user.domain.repository;

import java.time.Instant;
import com.agricontract.user.domain.model.ReadAuditEntry;

public interface ReadAuditRepository {
    // Append-only and durable on return; throws ReadAuditUnavailableException if the entry was not stored,
    // so the caller can refuse to hand out the data.
    void append(ReadAuditEntry entry);

    // Newest first. Every filter may be null; from is inclusive, to exclusive. page is zero-based.
    UserProfileRepository.PageSlice<ReadAuditEntry> search(String actorId, Instant from, Instant to, int page, int size);
}
