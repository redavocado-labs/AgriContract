package com.agricontract.user.application.dto;

import com.agricontract.user.domain.model.ReadAuditEntry;

import java.time.Instant;

// Who opened what, and when; never what it said.
public record KycReadRow(Instant accessedAt, String actorId, String actorRole, String resourceType,
                         String resourceId) {
    public static KycReadRow from(ReadAuditEntry e) {
        return new KycReadRow(e.accessedAt(), e.actorId(), e.actorRole(), e.resourceType().name(), e.resourceId());
    }
}
