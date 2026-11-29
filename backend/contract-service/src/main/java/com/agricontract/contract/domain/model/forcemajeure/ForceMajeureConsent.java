package com.agricontract.contract.domain.model.forcemajeure;

import com.agricontract.contract.domain.model.terms.CanonicalTerms;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;

/**
 * The presentedContentHash of the two force majeure consents (D127, golden-flow-api.yaml ForceMajeureClaimRequest and
 * ForceMajeureResolveRequest): SHA-256, lowercase hex, of the UTF-8 strings
 * <ul>
 *   <li>{@code CLAIM_FORCE_MAJEURE|milestoneId|eventKnownOn|remainingQuantityKg|lateReason|evidenceFileIds}:
 *       milestoneId lowercase, eventKnownOn YYYY-MM-DD, remainingQuantityKg with exactly three decimals, lateReason
 *       as sent (empty when null), the evidence file ids lowercase, sorted, joined with ",";</li>
 *   <li>{@code RESOLVE_FORCE_MAJEURE|milestoneId|forceMajeureClaimId|decision}: ids lowercase.</li>
 * </ul>
 */
public final class ForceMajeureConsent {
    public static final String CLAIM = "CLAIM_FORCE_MAJEURE";
    public static final String RESOLVE = "RESOLVE_FORCE_MAJEURE";

    private ForceMajeureConsent() {
    }

    public static String claimHash(String milestoneId, LocalDate eventKnownOn, BigDecimal remainingQuantityKg,
                                   String lateReason, List<String> evidenceFileIds) {
        String files = String.join(",", evidenceFileIds.stream().map(String::toLowerCase).sorted().toList());
        return CanonicalTerms.sha256(String.join("|", CLAIM, milestoneId.toLowerCase(), eventKnownOn.toString(),
                remainingQuantityKg.setScale(3, RoundingMode.UNNECESSARY).toPlainString(),
                lateReason == null ? "" : lateReason, files));
    }

    public static String resolveHash(String milestoneId, String forceMajeureClaimId, ForceMajeureDecision decision) {
        return CanonicalTerms.sha256(String.join("|", RESOLVE, milestoneId.toLowerCase(),
                forceMajeureClaimId.toLowerCase(), decision.name()));
    }
}
