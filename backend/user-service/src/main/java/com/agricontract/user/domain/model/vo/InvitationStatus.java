package com.agricontract.user.domain.model.vo;

// OrganizationInvitation.status. EXPIRED is never stored: a PENDING invitation past its end reads as EXPIRED.
public enum InvitationStatus {
    PENDING, ACCEPTED, DECLINED, CANCELLED, EXPIRED
}
