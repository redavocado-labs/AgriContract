package com.agricontract.user.domain.exception;

// A staff member whose own account is locked still holds a valid token for a few minutes; nothing they ask for is done
// (design §13, review of #965): 403 STAFF_ACCOUNT_LOCKED.
public class StaffAccountLockedException extends RuntimeException {
    public static final String CODE = "STAFF_ACCOUNT_LOCKED";

    public StaffAccountLockedException(String actorId) {
        super("The acting staff account is locked: " + actorId);
    }
}
