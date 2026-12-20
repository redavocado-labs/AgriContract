package com.agricontract.user.domain.exception;

// An ADMIN never locks its own account (user-service design §13): 403.
public class SelfStaffLockException extends RuntimeException {
    public SelfStaffLockException(String actorId) {
        super("An account cannot lock itself: " + actorId);
    }
}
