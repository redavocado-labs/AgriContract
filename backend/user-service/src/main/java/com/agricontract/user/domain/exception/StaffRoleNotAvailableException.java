package com.agricontract.user.domain.exception;

// createStaffAccount with a role an ADMIN may not create (D141: ADMIN accounts come only from the seed or the Keycloak
// console): 400 STAFF_ROLE_NOT_AVAILABLE.
public class StaffRoleNotAvailableException extends RuntimeException {
    public static final String CODE = "STAFF_ROLE_NOT_AVAILABLE";

    public StaffRoleNotAvailableException(String message) {
        super(message);
    }
}
