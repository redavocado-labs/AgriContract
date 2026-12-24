package com.agricontract.user.domain.model;

import com.agricontract.user.domain.model.vo.RepresentativeRequestType;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * What a legal representative without an account sent through the public form (design §10.5). organizationId is
 * null when the tax code has no organization; memberUserId is known only when the request came from a notice link.
 */
public record RepresentativeRequest(String requestId, String reviewId, String taxCode, String organizationId,
                                    String representativeName, String contact, RepresentativeRequestType type,
                                    String memberName, String memberUserId, List<String> documentIds,
                                    Instant receivedAt) {
    public RepresentativeRequest {
        Objects.requireNonNull(requestId, "requestId");
        Objects.requireNonNull(reviewId, "reviewId");
        Objects.requireNonNull(taxCode, "taxCode");
        Objects.requireNonNull(representativeName, "representativeName");
        Objects.requireNonNull(contact, "contact");
        Objects.requireNonNull(type, "type");
        documentIds = List.copyOf(documentIds);
        Objects.requireNonNull(receivedAt, "receivedAt");
    }
}
