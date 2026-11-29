package com.agricontract.contract.domain.model.termination;

import com.agricontract.contract.domain.model.consent.SignerRole;

import java.time.Instant;
import java.util.Objects;

/**
 * One party's proposal to end the contract by mutual agreement (D105, milestone-escrow 6.5). It lapses at expiresAt
 * (3 Vietnam business days) unless the other party confirms; there is no cancel and no reject.
 *
 * @param proposalNumber which of the proposer's 3 proposals on this contract it is
 * @param confirmedAt    null until the other party confirms
 */
public record MutualTerminationProposal(String proposalId, String contractId, SignerRole proposedBy,
                                        Instant proposedAt, Instant expiresAt, int proposalNumber,
                                        Instant confirmedAt) {
    public static final int MAX_PER_PARTY = 3;
    public static final int VALID_BUSINESS_DAYS = 3;

    public MutualTerminationProposal {
        Objects.requireNonNull(proposalId, "proposalId");
        Objects.requireNonNull(contractId, "contractId");
        Objects.requireNonNull(proposedBy, "proposedBy");
        Objects.requireNonNull(proposedAt, "proposedAt");
        Objects.requireNonNull(expiresAt, "expiresAt");
        if (!expiresAt.isAfter(proposedAt)) {
            throw new IllegalArgumentException("a proposal expires after it is made");
        }
        if (proposalNumber < 1 || proposalNumber > MAX_PER_PARTY) {
            throw new IllegalArgumentException("proposalNumber must be 1.." + MAX_PER_PARTY);
        }
    }

    /** Not confirmed and not expired at {@code now}; expiresAt itself is already too late. */
    public boolean openAt(Instant now) {
        return confirmedAt == null && now.isBefore(expiresAt);
    }

    public MutualTerminationProposal confirmed(Instant at) {
        return new MutualTerminationProposal(proposalId, contractId, proposedBy, proposedAt, expiresAt,
                proposalNumber, Objects.requireNonNull(at, "at"));
    }
}
