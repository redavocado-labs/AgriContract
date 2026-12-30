package com.agricontract.user.domain.model.vo;

// OrganizationAuthorization.status. NEEDS_MORE_DOCUMENTS of the contract is not used: a letter's review is rejected
// with the reason and a new letter is sent.
public enum AuthorizationStatus {
    IN_REVIEW, ACTIVE, EXPIRED, REVOKED, REJECTED
}
