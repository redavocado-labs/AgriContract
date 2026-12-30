package com.agricontract.user.application.dto;

import java.time.Instant;

// checkOrganizationAuthorityInternal. basis only when SIGN is allowed: contract-service stores it with the signature.
public record OrganizationAuthorityDecision(boolean allowed, String reason, Basis basis) {

    public record Basis(String kind, String signerDisplayName, String organizationName, String authorizationId,
                        String letterNumber, Instant authorizationExpiresAt) {
    }

    public static OrganizationAuthorityDecision refused(String reason) {
        return new OrganizationAuthorityDecision(false, reason, null);
    }

    public static OrganizationAuthorityDecision granted(Basis basis) {
        return new OrganizationAuthorityDecision(true, null, basis);
    }
}
