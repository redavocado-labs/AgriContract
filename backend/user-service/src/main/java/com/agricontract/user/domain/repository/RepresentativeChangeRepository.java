package com.agricontract.user.domain.repository;

import com.agricontract.user.domain.model.RepresentativeChange;

import java.util.Optional;

public interface RepresentativeChangeRepository {
    // Caller's transaction.
    void insert(RepresentativeChange change);

    Optional<RepresentativeChange> findChangeByReview(String reviewId);

    Optional<RepresentativeChange> findById(String changeId);
}
