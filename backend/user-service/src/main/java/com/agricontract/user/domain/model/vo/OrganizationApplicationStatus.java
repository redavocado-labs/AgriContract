package com.agricontract.user.domain.model.vo;

// What the applicant sees (design §10.6, OrganizationApplicationStatus).
public enum OrganizationApplicationStatus {
    SUBMITTED,
    NEEDS_MORE_DOCUMENTS,
    APPROVED,
    REJECTED;

    public boolean isOpen() {
        return this == SUBMITTED || this == NEEDS_MORE_DOCUMENTS;
    }
}
