package com.agricontract.user.domain.model.vo;

// state-machines.md "Organization and authority". An organization row is only written when two OPERATORs approve,
// so it starts VERIFIED; PENDING_REVIEW and REJECTED live on the application until then.
public enum OrganizationStatus {
    PENDING_REVIEW,
    VERIFIED,
    REJECTED,
    SUSPENDED
}
