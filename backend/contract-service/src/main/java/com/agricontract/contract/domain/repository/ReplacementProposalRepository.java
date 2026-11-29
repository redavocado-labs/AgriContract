package com.agricontract.contract.domain.repository;

import com.agricontract.contract.domain.model.replacement.ReplacementProposal;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** D128 replacement proposals; writes run under the old contract's row lock. */
public interface ReplacementProposalRepository {
    void insert(ReplacementProposal proposal);

    /** Every proposal of the old contract, oldest first. */
    List<ReplacementProposal> findByContractId(String contractId);

    /** The proposal of a replacement draft. */
    Optional<ReplacementProposal> findByReplacementContractId(String replacementContractId);

    void markConfirmed(ReplacementProposal confirmed);

    /** Closes the proposal of this draft; a proposal already closed is left as it is. */
    void close(String replacementContractId, Instant at);

    /** Drafts whose proposal is still unclosed at expiresAt <= now, oldest first. */
    List<String> findExpiredDraftIds(Instant now, int limit);
}
