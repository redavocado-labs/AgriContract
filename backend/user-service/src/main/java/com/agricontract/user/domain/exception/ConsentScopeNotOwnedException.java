package com.agricontract.user.domain.exception;

// 403: the RFQ, listing or contract belongs to another organization.
public class ConsentScopeNotOwnedException extends RuntimeException {
    public static final String CODE = "CONSENT_SCOPE_NOT_OWNED";

    public ConsentScopeNotOwnedException() {
        super("This RFQ, listing or contract does not belong to your organization");
    }
}
