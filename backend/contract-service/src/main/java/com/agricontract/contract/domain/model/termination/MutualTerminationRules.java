package com.agricontract.contract.domain.model.termination;

import com.agricontract.contract.domain.exception.ContractConflictException;
import com.agricontract.contract.domain.model.consent.SignerRole;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * D105 proposal rules over every proposal of one contract. Pure: the caller holds the contract row lock, so the list
 * is complete and nobody else is writing it.
 */
public final class MutualTerminationRules {
    private MutualTerminationRules() {
    }

    /**
     * @return empty when the caller's own proposal is still open (a repeat is a no-op 204), else the number of the
     *         new proposal
     */
    public static Optional<Integer> nextProposalNumber(SignerRole caller, List<MutualTerminationProposal> all,
                                                       Instant now) {
        Optional<MutualTerminationProposal> open = open(all, now);
        if (open.isPresent()) {
            if (open.get().proposedBy() == caller) {
                return Optional.empty();
            }
            throw new ContractConflictException(ContractConflictException.MUTUAL_PROPOSAL_CONFLICT,
                    "The other party has an open proposal to end this contract; confirm it instead.");
        }
        long used = all.stream().filter(p -> p.proposedBy() == caller).count();
        if (used >= MutualTerminationProposal.MAX_PER_PARTY) {
            throw new ContractConflictException(ContractConflictException.MUTUAL_PROPOSAL_LIMIT,
                    "This party already made " + MutualTerminationProposal.MAX_PER_PARTY
                            + " proposals to end this contract.");
        }
        return Optional.of((int) used + 1);
    }

    /** The open proposal the caller may confirm: made by the other party, not expired. */
    public static MutualTerminationProposal confirmable(SignerRole caller, List<MutualTerminationProposal> all,
                                                        Instant now) {
        MutualTerminationProposal open = open(all, now).orElseThrow(() -> new ContractConflictException(
                ContractConflictException.MUTUAL_PROPOSAL_CONFLICT,
                "There is no open proposal to end this contract; it may have expired."));
        if (open.proposedBy() == caller) {
            throw new ContractConflictException(ContractConflictException.MUTUAL_PROPOSAL_CONFLICT,
                    "The other party must confirm your proposal.");
        }
        return open;
    }

    public static Optional<MutualTerminationProposal> open(List<MutualTerminationProposal> all, Instant now) {
        return all.stream().filter(p -> p.openAt(now)).findFirst();
    }

    public static long used(SignerRole role, List<MutualTerminationProposal> all) {
        return all.stream().filter(p -> p.proposedBy() == role).count();
    }
}
