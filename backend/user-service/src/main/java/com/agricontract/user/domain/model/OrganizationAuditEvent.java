package com.agricontract.user.domain.model;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * One append-only audit row for an organization, application or review (design §10.7): who, in which role, when,
 * which organization, what, the request id, and the reason or details. A correction is a new row.
 */
public record OrganizationAuditEvent(String actorId, String actorRole, String action, String organizationId,
                                     String applicationId, String reviewId, String reason,
                                     Map<String, Object> details, Instant occurredAt) {
    public OrganizationAuditEvent {
        Objects.requireNonNull(actorId, "actorId");
        Objects.requireNonNull(actorRole, "actorRole");
        Objects.requireNonNull(action, "action");
        Objects.requireNonNull(occurredAt, "occurredAt");
        details = details == null ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(details));
    }
}
