package com.agricontract.contract.domain.model.replacement;

import com.agricontract.contract.domain.exception.ContractConflictException;
import com.agricontract.contract.domain.model.consent.SignerRole;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * D128 proposal rules over every replacement proposal of one contract, the D105 pattern: one open proposal at a time,
 * at most 3 per party (expired ones count), only the other party confirms. Pure: the caller holds the contract row
 * lock, so the list is complete.
 */
public final class ReplacementRules {
    private ReplacementRules() {
    }

    /** The number of the caller's next proposal; 409 while any proposal is open or the caller used its 3. */
    public static int nextProposalNumber(SignerRole caller, List<ReplacementProposal> all, Instant now) {
        Optional<ReplacementProposal> open = open(all, now);
        if (open.isPresent()) {
            throw new ContractConflictException(ContractConflictException.MUTUAL_PROPOSAL_CONFLICT,
                    open.get().proposedBy() == caller
                            ? "Your replacement proposal is still open; withdraw its draft to propose other terms."
                            : "The other party has an open replacement proposal; confirm it or let it lapse.");
        }
        long used = used(caller, all);
        if (used >= ReplacementProposal.MAX_PER_PARTY) {
            throw new ContractConflictException(ContractConflictException.MUTUAL_PROPOSAL_LIMIT,
                    "This party already made " + ReplacementProposal.MAX_PER_PARTY
                            + " proposals to replace this contract.");
        }
        return (int) used + 1;
    }

    /**
     * The open proposal the caller may confirm: made by the other party, not expired. Empty when the caller already
     * confirmed it (a repeat is a no-op).
     */
    public static Optional<ReplacementProposal> confirmable(SignerRole caller, List<ReplacementProposal> all,
                                                            Instant now) {
        ReplacementProposal open = open(all, now).orElseThrow(() -> new ContractConflictException(
                ContractConflictException.MUTUAL_PROPOSAL_CONFLICT,
                "There is no open proposal to replace this contract; it may have expired."));
        if (open.proposedBy() == caller) {
            throw new ContractConflictException(ContractConflictException.MUTUAL_PROPOSAL_CONFLICT,
                    "The other party must confirm your replacement proposal.");
        }
        return open.confirmedAt() == null ? Optional.of(open) : Optional.empty();
    }

    public static Optional<ReplacementProposal> open(List<ReplacementProposal> all, Instant now) {
        return all.stream().filter(p -> p.openAt(now)).findFirst();
    }

    public static long used(SignerRole role, List<ReplacementProposal> all) {
        return all.stream().filter(p -> p.proposedBy() == role).count();
    }
}
