package com.agricontract.user.domain.exception;

// The last active ADMIN cannot be locked, so there is always someone to create staff accounts (design §13): 409.
public class LastAdminProtectedException extends RuntimeException {
    public static final String CODE = "LAST_ADMIN_PROTECTED";

    public LastAdminProtectedException() {
        super("The last active ADMIN account cannot be locked");
    }
}
