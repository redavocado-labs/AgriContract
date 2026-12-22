package com.agricontract.user.domain.model;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * A change of legal representative waiting for two OPERATORs (design §10.5, submitRepresentativeChange). The new
 * representative is a member of the organization (newRepresentativeUserId) or has no account yet (their email).
 */
public record RepresentativeChange(String changeId, String reviewId, String organizationId, String submittedByUserId,
                                   String newRepresentativeName, String newRepresentativeUserId,
                                   String newRepresentativeContact, List<String> documentIds,
                                   Instant submittedAt) {
    public RepresentativeChange {
        Objects.requireNonNull(changeId, "changeId");
        Objects.requireNonNull(reviewId, "reviewId");
        Objects.requireNonNull(organizationId, "organizationId");
        Objects.requireNonNull(submittedByUserId, "submittedByUserId");
        Objects.requireNonNull(newRepresentativeName, "newRepresentativeName");
        if (newRepresentativeUserId == null && (newRepresentativeContact == null || newRepresentativeContact.isBlank())) {
            throw new IllegalArgumentException("Give newRepresentativeUserId, or newRepresentativeContact when the new"
                    + " representative has no account");
        }
        documentIds = List.copyOf(documentIds);
        Objects.requireNonNull(submittedAt, "submittedAt");
    }
}
