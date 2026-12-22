package com.agricontract.user.domain.exception;

// 403: the member does not hold the permission the action needs right now (design §10.3).
public class OrganizationPermissionDeniedException extends RuntimeException {
    public static final String CODE = "ORGANIZATION_PERMISSION_REQUIRED";

    public OrganizationPermissionDeniedException(String message) {
        super(message);
    }
}
