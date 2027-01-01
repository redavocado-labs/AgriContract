package com.agricontract.contract.domain.model.history;

import com.agricontract.contract.domain.model.consent.SignerRole;

import java.time.Instant;
import java.util.Objects;

/**
 * One terms change while the contract was negotiated (#1052): who, when, and the canonical terms before and after.
 * termsVersion is the version the change made (2 for the first change).
 */
public record TermsRevision(String contractId, int termsVersion, SignerRole revisedBy, Instant revisedAt,
                            String previousTerms, String revisedTerms) {
    public TermsRevision {
        Objects.requireNonNull(contractId, "contractId");
        Objects.requireNonNull(revisedBy, "revisedBy");
        Objects.requireNonNull(revisedAt, "revisedAt");
        Objects.requireNonNull(previousTerms, "previousTerms");
        Objects.requireNonNull(revisedTerms, "revisedTerms");
        if (termsVersion < 2) {
            throw new IllegalArgumentException("a revision makes version 2 or later");
        }
    }
}
