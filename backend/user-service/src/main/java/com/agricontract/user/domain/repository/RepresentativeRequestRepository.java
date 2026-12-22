package com.agricontract.user.domain.repository;

import com.agricontract.user.domain.model.RepresentativeRequest;

import java.util.Optional;

public interface RepresentativeRequestRepository {
    // Caller's transaction.
    void insert(RepresentativeRequest request);

    Optional<RepresentativeRequest> findByReview(String reviewId);
}
