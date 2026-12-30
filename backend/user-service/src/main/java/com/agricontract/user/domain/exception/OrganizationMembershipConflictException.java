package com.agricontract.user.domain.exception;

import lombok.Getter;

// 409 on members, invitations and authorization letters (#837). ORGANIZATION_MEMBER_STATE_CONFLICT: the member's or
// organization's state does not allow the action. ORGANIZATION_INVITATION_STATE_CONFLICT: the invitation is decided,
// expired or already open. ORGANIZATION_AUTHORIZATION_STATE_CONFLICT: a letter for this member is already in review.
@Getter
public class OrganizationMembershipConflictException extends RuntimeException {
    public static final String MEMBER = "ORGANIZATION_MEMBER_STATE_CONFLICT";
    public static final String INVITATION = "ORGANIZATION_INVITATION_STATE_CONFLICT";
    public static final String AUTHORIZATION = "ORGANIZATION_AUTHORIZATION_STATE_CONFLICT";

    private final String reason;

    public OrganizationMembershipConflictException(String reason, String message) {
        super(message);
        this.reason = reason;
    }
}
