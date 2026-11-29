package com.agricontract.inspection.application.exception;

/** A well-formed signed-contract command names an organisation absent from the allowlist. */
public final class UnknownLevel2OrganisationException extends RuntimeException {
    public UnknownLevel2OrganisationException() {
        super("Unknown Level 2 allowlist organisation; inspect the restricted DLQ");
    }
}
