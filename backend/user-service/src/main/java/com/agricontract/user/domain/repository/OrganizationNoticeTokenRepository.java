package com.agricontract.user.domain.repository;

import java.time.Instant;
import java.util.Optional;

// Single-use tokens of the notice links (design §10.5); only the SHA-256 of a token is stored.
public interface OrganizationNoticeTokenRepository {

    // Caller's transaction.
    void insert(String tokenHash, String organizationId, String memberUserId, Instant createdAt);

    // Marks the token used and returns whom it names; empty when unknown, already used or of another organization
    // (then it stays unused). Caller's transaction.
    Optional<NoticeTarget> use(String tokenHash, String organizationId, Instant at);

    record NoticeTarget(String organizationId, String memberUserId) {
    }
}
