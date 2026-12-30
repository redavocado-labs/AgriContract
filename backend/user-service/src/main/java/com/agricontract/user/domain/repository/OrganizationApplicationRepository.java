package com.agricontract.user.domain.repository;

import com.agricontract.user.domain.model.OrganizationApplication;

import java.util.List;
import java.util.Optional;

public interface OrganizationApplicationRepository {

    // Insert with its documents. Caller's transaction.
    void insert(OrganizationApplication application);

    // Status, decision and documents. Caller's transaction.
    void update(OrganizationApplication application);

    Optional<OrganizationApplication> findById(String applicationId);

    // SELECT ... FOR UPDATE. Caller's transaction.
    Optional<OrganizationApplication> lockById(String applicationId);

    // The applicant's own, newest first.
    List<OrganizationApplication> findByApplicant(String applicantUserId);

    // The approved application that opened the organization (the first one approved for it); later ones joined it.
    Optional<OrganizationApplication> findOpening(String organizationId);

    // SUBMITTED or NEEDS_MORE_DOCUMENTS.
    boolean existsOpenByApplicant(String applicantUserId);

    // Applications (any status) by other accounts for this tax code: an anomaly signal (design §10.7).
    boolean existsByTaxCodeFromAnotherApplicant(String taxCode, String applicantUserId);

    // SHARED_CONTACT (design §10.7): this representative email was declared under another tax code. Case ignored.
    boolean existsByContactUnderAnotherTaxCode(String contact, String taxCode);
}
