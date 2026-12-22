package com.agricontract.user.domain.exception;

// v1: an account belongs to one organization (design §10.1).
public class DuplicateMembershipException extends RuntimeException {
    public DuplicateMembershipException(String userId) {
        super("The account already belongs to an organization: " + userId);
    }
}
