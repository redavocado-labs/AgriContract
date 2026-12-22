package com.agricontract.user.domain.exception;

// The tax code already has an organization: a concurrent approval wrote it first.
public class DuplicateOrganizationException extends RuntimeException {
    public DuplicateOrganizationException(String taxCode) {
        super("An organization already exists for tax code " + taxCode);
    }
}
