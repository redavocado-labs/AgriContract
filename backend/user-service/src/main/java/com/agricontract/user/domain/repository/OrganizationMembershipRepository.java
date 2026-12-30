package com.agricontract.user.domain.repository;

import com.agricontract.user.domain.model.OrganizationMembership;

import java.util.Optional;

public interface OrganizationMembershipRepository {

    // Insert only; an account already in an organization raises DuplicateMembershipException (v1: one per account).
    void insert(OrganizationMembership membership);

    // Status of an existing membership. Caller's transaction.
    void update(OrganizationMembership membership);

    Optional<OrganizationMembership> findByUser(String userId);

    // SELECT ... FOR UPDATE. Caller's transaction.
    Optional<OrganizationMembership> lockByUser(String userId);

    // Members suspended on this review, locked. Caller's transaction.
    java.util.List<OrganizationMembership> lockSuspendedByReview(String reviewId);

    // Loads no entity, so a locked read after it is fresh.
    Optional<String> organizationIdOf(String userId);

    // Oldest member first.
    java.util.List<OrganizationMembership> findByOrganization(String organizationId);

    // Caller's transaction, under the organization's lock.
    void delete(String userId);

    long countSigners(String organizationId, java.time.Instant now);
}
