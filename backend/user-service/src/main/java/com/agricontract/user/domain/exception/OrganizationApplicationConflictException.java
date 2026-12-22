package com.agricontract.user.domain.exception;

import lombok.Getter;

// 409 ORGANIZATION_APPLICATION_STATE_CONFLICT: the caller already belongs to an organization or has an open
// application (v1: one organization per account, design §10.1), or the application is not waiting for documents.
@Getter
public class OrganizationApplicationConflictException extends RuntimeException {
    public static final String STATE_CONFLICT = "ORGANIZATION_APPLICATION_STATE_CONFLICT";

    private final String reason = STATE_CONFLICT;

    public OrganizationApplicationConflictException(String message) {
        super(message);
    }
}
