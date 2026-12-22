package com.agricontract.audit.domain.repository;

import com.agricontract.audit.domain.model.SubjectType;

import java.time.Instant;

/**
 * listAuditRecordsForAdmin filters (D97, #900); every field is optional. contractId keeps the records whose subject is
 * that contract; sourceEventType matches exactly; created_at falls in the half-open range [from, to).
 */
public record GlobalRecordFilter(SubjectType subjectType, String contractId, String sourceEventType, Instant from,
                                 Instant to) {
}
