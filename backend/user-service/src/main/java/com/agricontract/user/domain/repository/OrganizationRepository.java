package com.agricontract.user.domain.repository;

import com.agricontract.user.domain.model.Organization;

import java.util.Optional;

public interface OrganizationRepository {

    // Insert only. Caller's transaction. A second organization with the same tax code raises
    // DuplicateOrganizationException (taxCode UNIQUE, also for two approvals at once).
    void insert(Organization organization);

    // Status, representative or bank account of an existing organization. Caller's transaction.
    void update(Organization organization);

    Optional<Organization> findById(String organizationId);

    // Lock order (organization writes): review, application, organization, membership. Caller's transaction; do not
    // read the same organization unlocked earlier in it.
    Optional<Organization> lockById(String organizationId);

    // As lockById. A tax code without an organization locks nothing; two first approvals of it then meet on the
    // UNIQUE tax code (DuplicateOrganizationException).
    Optional<Organization> lockByTaxCode(String taxCode);

    // reputation.locked / unlocked for the organization: applied only when lockRevision is newer than the stored one,
    // in one statement. until null = no lock left. Caller's transaction; false when stale or unknown.
    boolean applyLockChange(String organizationId, java.time.Instant until, long lockRevision);

    Optional<Organization> findByTaxCode(String taxCode);
}
