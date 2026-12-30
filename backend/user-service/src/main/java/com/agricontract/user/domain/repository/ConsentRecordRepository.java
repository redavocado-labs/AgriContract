package com.agricontract.user.domain.repository;

import com.agricontract.user.domain.model.ConsentRecord;
import com.agricontract.user.domain.model.vo.ConsentCode;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/** The append-only consent ledger. The current state of a consent is its newest record. */
public interface ConsentRecordRepository {

    /**
     * What one caller may see: their own consents and, when organizationId is not null, their organization's. code and
     * scopeId narrow it when not null.
     */
    record Visible(String userId, String organizationId, ConsentCode code, String scopeId) {
    }

    // Caller's transaction, with its consent.changed event.
    void append(ConsentRecord record);

    Optional<ConsentRecord> findByRecordId(String consentRecordId);

    // The newest record per consent, newest change first.
    List<ConsentRecord> findCurrent(Visible visible);

    // Newest first.
    List<ConsentRecord> findHistory(Visible visible, int page, int size);

    long countHistory(Visible visible);

    // The newest record per code and scope among these scope ids, whoever gave it.
    List<ConsentRecord> findCurrentByScopeIds(Collection<String> scopeIds);
}
