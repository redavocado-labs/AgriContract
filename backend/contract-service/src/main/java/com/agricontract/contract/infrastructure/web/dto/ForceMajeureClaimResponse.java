package com.agricontract.contract.infrastructure.web.dto;

import com.agricontract.contract.application.dto.ForceMajeureCommands;
import com.agricontract.contract.domain.model.breach.BreachCase;
import com.agricontract.contract.domain.model.breach.BreachCaseStatus;
import com.agricontract.contract.domain.model.forcemajeure.ForceMajeureClaim;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.math.BigDecimal;
import java.util.List;

/**
 * ForceMajeureClaimView (golden-flow-api.yaml, D127). decision and resolvedAt are those of the case: null while it
 * waits for an ARBITRATOR, a contested claim included. Who decided it is on the claim's BreachCase (getBreachCase with
 * the forceMajeureClaimId), as the schema allows no other key here.
 */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record ForceMajeureClaimResponse(String forceMajeureClaimId, String contractId, String milestoneId,
                                        int milestoneIndex, int claimNumber, String eventKnownOn,
                                        String reportDeadline, boolean late, String lateReason,
                                        BigDecimal remainingQuantityKg, BigDecimal committedQuantity,
                                        List<String> evidenceFileIds, String claimedAt, String status,
                                        String decision, String resolvedAt, String contestStatus,
                                        String contestDeadline, String heldBreachCaseId) {

    public static ForceMajeureClaimResponse from(ForceMajeureCommands.ClaimView view) {
        ForceMajeureClaim c = view.claim();
        BreachCase b = view.breachCase();
        boolean resolved = b.status() == BreachCaseStatus.RESOLVED;
        return new ForceMajeureClaimResponse(c.forceMajeureClaimId(), c.contractId(), c.milestoneId(),
                c.milestoneIndex(), c.claimNumber(), c.eventKnownOn().toString(), c.reportDeadline().toString(),
                c.late(), c.lateReason(), c.remainingQuantityKg().stripTrailingZeros(),
                c.committedQuantity().stripTrailingZeros(), b.evidenceFileIds(), c.claimedAt().toString(),
                b.status().name(), resolved && c.decision() != null ? c.decision().name() : null,
                resolved ? b.resolvedAt().toString() : null, b.contestStatus().name(),
                b.contestDeadline() == null ? null : b.contestDeadline().toString(), c.heldBreachCaseId());
    }

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Page(List<ForceMajeureClaimResponse> content, int page, int size, long totalElements,
                       int totalPages) {
        public static Page from(ForceMajeureCommands.ClaimPage page) {
            return new Page(page.content().stream().map(ForceMajeureClaimResponse::from).toList(), page.page(),
                    page.size(), page.totalElements(), page.totalPages());
        }
    }
}
