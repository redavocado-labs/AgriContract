package com.agricontract.user.application.exception;

// Keycloak already has an account with this email (or username).
public class IdentityAccountExistsException extends RuntimeException {
    public IdentityAccountExistsException() {
        super("An account with this email already exists");
    }
}
