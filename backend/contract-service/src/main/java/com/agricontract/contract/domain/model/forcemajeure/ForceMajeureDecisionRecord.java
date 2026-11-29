package com.agricontract.contract.domain.model.forcemajeure;

import java.time.Instant;
import java.util.Objects;

/**
 * One ARBITRATOR decision on a force majeure claim (D127), with the RESOLVE_FORCE_MAJEURE_AS_ARBITRATOR consent it was
 * made under. Append-only: a contested claim has two, the second by another ARBITRATOR.
 */
public record ForceMajeureDecisionRecord(String decisionId, String forceMajeureClaimId, int decisionNumber,
                                         ForceMajeureDecision decision, String arbitratorId, String statementCode,
                                         String statementVersion, String statementHash, String presentedContentHash,
                                         Instant decidedAt) {
    public ForceMajeureDecisionRecord {
        Objects.requireNonNull(decisionId, "decisionId");
        Objects.requireNonNull(forceMajeureClaimId, "forceMajeureClaimId");
        Objects.requireNonNull(decision, "decision");
        Objects.requireNonNull(arbitratorId, "arbitratorId");
        Objects.requireNonNull(statementCode, "statementCode");
        Objects.requireNonNull(statementVersion, "statementVersion");
        Objects.requireNonNull(statementHash, "statementHash");
        Objects.requireNonNull(presentedContentHash, "presentedContentHash");
        Objects.requireNonNull(decidedAt, "decidedAt");
        if (decisionNumber < 1 || decisionNumber > 2) {
            throw new IllegalArgumentException("a claim has at most two decisions");
        }
    }
}
