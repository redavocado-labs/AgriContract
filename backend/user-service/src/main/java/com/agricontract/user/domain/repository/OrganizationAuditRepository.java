package com.agricontract.user.domain.repository;

import com.agricontract.user.domain.model.OrganizationAuditEvent;

public interface OrganizationAuditRepository {
    // Append-only. Caller's transaction, so the audit row commits with the change it records.
    void append(OrganizationAuditEvent event);
}
