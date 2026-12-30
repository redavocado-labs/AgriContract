package com.agricontract.contract.domain.model.termination;

import com.agricontract.contract.domain.model.consent.SignerRole;
import com.agricontract.contract.domain.model.milestone.Milestone;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Objects;

/**
 * Why a contract is ending (D105, #242), stored with the contract-level remedy decision that moves its money and
 * kept after TERMINATED as evidence. contract.terminated is built from it once escrow clears the lock (D93).
 *
 * @param remedyDecisionId      the contract-level decision; one termination per decision
 * @param requestedBy           the party that executed the termination or confirmed the mutual proposal; never read
 *                              as the breaching party
 * @param attributionDecisionId the final fault decision the injured party terminated on; null for a mutual one
 * @param breachCaseId          the breach case of that decision, null when it has none
 * @param affectedMilestoneIds  the milestones not SETTLED when the termination was decided
 */
public record ContractTermination(String remedyDecisionId, String contractId, TerminationType terminationType,
                                  SignerRole requestedBy, String attributionDecisionId, String breachCaseId,
                                  List<String> affectedMilestoneIds, Instant createdAt) {
    public ContractTermination {
        Objects.requireNonNull(remedyDecisionId, "remedyDecisionId");
        Objects.requireNonNull(contractId, "contractId");
        Objects.requireNonNull(terminationType, "terminationType");
        Objects.requireNonNull(requestedBy, "requestedBy");
        Objects.requireNonNull(createdAt, "createdAt");
        affectedMilestoneIds = List.copyOf(affectedMilestoneIds);
        if ((terminationType == TerminationType.TERMINATION_FOR_BREACH) != (attributionDecisionId != null)) {
            throw new IllegalArgumentException("only a termination for breach has an attribution decision");
        }
        if (attributionDecisionId == null && breachCaseId != null) {
            throw new IllegalArgumentException("a breach case comes only with an attribution decision");
        }
    }

    /**
     * What goes back to the listing (product design 8b.2, #820): the sum of what the seller still owed for the
     * milestones this termination abandoned, null when there is none. After a partial force majeure approval that is
     * the reduced quantity (D127): the rest may be lost.
     *
     * @param milestones the milestones of the contract
     */
    public BigDecimal undeliveredQuantity(List<Milestone> milestones) {
        List<Milestone> abandoned = milestones.stream()
                .filter(m -> affectedMilestoneIds.contains(m.milestoneId())).toList();
        if (abandoned.size() != affectedMilestoneIds.size()) {
            throw new IllegalStateException("Termination " + remedyDecisionId + " abandoned "
                    + affectedMilestoneIds.size() + " milestones, found " + abandoned.size());
        }
        return abandoned.stream().map(Milestone::deliverableQuantity).reduce(BigDecimal::add).orElse(null);
    }
}
