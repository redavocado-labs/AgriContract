package com.agricontract.user.domain.repository;

import java.time.Instant;
import java.util.Optional;

// Single-use tokens of the notice links (design §10.5); only the SHA-256 of a token is stored.
public interface OrganizationNoticeTokenRepository {

    // Caller's transaction.
    void insert(String tokenHash, String organizationId, String memberUserId, Instant createdAt);

    // Marks the token used and returns whom it names; empty when unknown or already used. Caller's transaction.
    Optional<NoticeTarget> use(String tokenHash, Instant at);

    record NoticeTarget(String organizationId, String memberUserId) {
    }
}
