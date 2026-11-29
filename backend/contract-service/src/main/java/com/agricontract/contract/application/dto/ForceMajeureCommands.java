package com.agricontract.contract.application.dto;

import com.agricontract.contract.domain.model.breach.BreachCase;
import com.agricontract.contract.domain.model.forcemajeure.ForceMajeureClaim;
import com.agricontract.contract.domain.model.forcemajeure.ForceMajeureDecision;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** claimForceMajeure, resolveForceMajeure and the reads of a claim (D127, #244). */
public final class ForceMajeureCommands {
    private ForceMajeureCommands() {
    }

    /** The seller's claim: 1..10 unique evidence file ids, each the seller's own READY upload for the milestone. */
    public record Claim(String contractId, String milestoneId, String actorId, UUID idempotencyKey,
                        LocalDate eventKnownOn, BigDecimal remainingQuantityKg, String lateReason,
                        List<String> evidenceFileIds, String statementVersion, String presentedContentHash) {
    }

    /** The ARBITRATOR's decision on the milestone's claim under review, exactly as filed. */
    public record Resolve(String contractId, String milestoneId, String actorId, UUID idempotencyKey,
                          ForceMajeureDecision decision, String statementVersion, String presentedContentHash) {
    }

    /** A claim as it stands: what the seller filed and its BreachCase (status, decision time, contest window). */
    public record ClaimView(ForceMajeureClaim claim, BreachCase breachCase) {
    }

    public record ClaimPage(List<ClaimView> content, int page, int size, long totalElements, int totalPages) {
    }
}
