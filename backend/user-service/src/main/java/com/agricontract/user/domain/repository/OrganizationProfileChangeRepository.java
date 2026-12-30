package com.agricontract.user.domain.repository;

import com.agricontract.user.domain.model.OrganizationProfileChange;

import java.util.Optional;

public interface OrganizationProfileChangeRepository {
    // Caller's transaction.
    void insert(OrganizationProfileChange change);

    Optional<OrganizationProfileChange> findProfileChange(String changeId);

    Optional<OrganizationProfileChange> findProfileChangeByReview(String reviewId);
}
