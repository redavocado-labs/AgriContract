package com.agricontract.user.domain.repository;

import com.agricontract.user.domain.model.Organization;

import java.util.Optional;

public interface OrganizationRepository {

    // Insert only. Caller's transaction. A second organization with the same tax code raises
    // DuplicateOrganizationException (taxCode UNIQUE, also for two approvals at once).
    void insert(Organization organization);

    // Status or representative account of an existing organization. Caller's transaction.
    void update(Organization organization);

    Optional<Organization> findById(String organizationId);

    Optional<Organization> findByTaxCode(String taxCode);
}
