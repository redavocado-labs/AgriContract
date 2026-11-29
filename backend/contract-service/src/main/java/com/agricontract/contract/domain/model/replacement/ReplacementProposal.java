package com.agricontract.contract.domain.model.replacement;

import com.agricontract.contract.domain.exception.ContractConflictException;
import com.agricontract.contract.domain.model.consent.SignerRole;

import java.time.Instant;
import java.util.Objects;

/**
 * One party's proposal to replace an ACTIVE contract (D128, milestone-escrow 6.6): the replacement draft it created,
 * open until it lapses at expiresAt (3 Vietnam business days) or is closed. The other party confirms it, which opens
 * signing of the draft; there is no negotiation and no reject.
 *
 * @param replacementContractId the draft, OFFERED with replacesContractId = contractId
 * @param proposalNumber        which of the proposer's 3 proposals on this contract it is
 * @param confirmedAt           null until the other party confirms
 * @param closedAt              set when the draft is withdrawn, expires or commits the replacement
 */
public record ReplacementProposal(String replacementContractId, String contractId, SignerRole proposedBy,
                                  Instant proposedAt, Instant expiresAt, int proposalNumber, Instant confirmedAt,
                                  Instant closedAt) {
    public static final int MAX_PER_PARTY = 3;
    public static final int VALID_BUSINESS_DAYS = 3;

    public ReplacementProposal {
        Objects.requireNonNull(replacementContractId, "replacementContractId");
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

    /** Not closed and not expired at {@code now}; expiresAt itself is already too late. */
    public boolean openAt(Instant now) {
        return closedAt == null && now.isBefore(expiresAt);
    }

    /** 409 NOT_SIGNABLE unless the draft may be signed now: open and confirmed by the other party. */
    public void requireSignable(Instant now) {
        if (!openAt(now)) {
            throw new ContractConflictException(ContractConflictException.NOT_SIGNABLE,
                    "This replacement proposal has lapsed; propose the replacement again.");
        }
        if (confirmedAt == null) {
            throw new ContractConflictException(ContractConflictException.NOT_SIGNABLE,
                    "The other party has not confirmed this replacement yet; it can be signed once confirmed.");
        }
    }

    public ReplacementProposal confirmed(Instant at) {
        return new ReplacementProposal(replacementContractId, contractId, proposedBy, proposedAt, expiresAt,
                proposalNumber, Objects.requireNonNull(at, "at"), closedAt);
    }
}
