package com.agricontract.audit.application.dto;

import com.agricontract.audit.domain.model.SubjectType;

import java.time.Instant;

/** listAuditRecordsForAdmin filters as the web layer read them (#900); every field is optional. */
public record AdminRecordsQuery(SubjectType subjectType, String contractId, String eventType, Instant from,
                                Instant to) {
    public static AdminRecordsQuery none() {
        return new AdminRecordsQuery(null, null, null, null, null);
    }

    public static AdminRecordsQuery of(SubjectType subjectType) {
        return new AdminRecordsQuery(subjectType, null, null, null, null);
    }
}
