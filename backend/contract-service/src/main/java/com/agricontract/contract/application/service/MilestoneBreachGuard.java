package com.agricontract.contract.application.service;

import com.agricontract.contract.application.port.ContractEventPublisher;
import com.agricontract.contract.application.port.TransactionRunner;
import com.agricontract.contract.domain.exception.ContractConflictException;
import com.agricontract.contract.domain.model.Contract;
import com.agricontract.contract.domain.model.breach.BreachCase;
import com.agricontract.contract.domain.model.breach.BreachReasonCode;
import com.agricontract.contract.domain.model.milestone.Milestone;
import com.agricontract.contract.domain.model.milestone.MilestoneStatus;
import com.agricontract.contract.domain.repository.BreachCaseRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * The milestone side of #240 (D125). An undecided NON_DELIVERY case holds the seller's weighing and an undecided
 * FAILURE_TO_RECEIVE case the buyer's receipt, so the delivery cannot move on under a decision about it. A clean
 * settlement whose seller weight falls short of the committed quantity by shortfallPenaltyThreshold or more opens a
 * SHORTFALL case for the ARBITRATOR (design §4 branch 2); the money of what was delivered is not held back.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MilestoneBreachGuard {
    private final BreachCaseRepository breachCases;
    private final ContractEventPublisher events;
    private final TransactionRunner transactions;

    /** 409 MILESTONE_ACTION_NOT_ALLOWED while a case of {@code reason} on the milestone is undecided. */
    public void requireNoUndecided(String milestoneId, BreachReasonCode reason, String action) {
        boolean held = breachCases.findAllByMilestoneId(milestoneId).stream()
                .anyMatch(c -> c.breachReasonCode() == reason && c.undecided());
        if (held) {
            throw new ContractConflictException(ContractConflictException.MILESTONE_ACTION_NOT_ALLOWED,
                    "A " + reason + " report on this milestone waits for its decision; " + action
                            + " is not possible until then.");
        }
    }

    /** Opens the SHORTFALL case of a just SETTLED milestone when Delta 1 reaches the signed threshold. */
    public void openShortfallIfDue(Contract contract, Milestone milestone, Instant now) {
        transactions.requireTransaction();
        if (milestone.status() != MilestoneStatus.SETTLED || milestone.sellerWeighing() == null) {
            return;
        }
        // D127: after an approved partial force majeure claim the seller owes the new quantity only.
        BigDecimal committed = milestone.deliverableQuantity();
        BigDecimal missing = committed.subtract(milestone.sellerWeighing().declaredWeight());
        BigDecimal threshold = contract.getCoffeeTerms().snapshot().negotiated().shortfallPenaltyThreshold();
        if (missing.signum() <= 0 || missing.divide(committed, 10, RoundingMode.HALF_UP).compareTo(threshold) < 0) {
            return;
        }
        BreachCase opened = BreachCase.openedBySystem(UUID.randomUUID().toString(),
                contract.getContractId().value(), milestone.milestoneId(), BreachReasonCode.SHORTFALL,
                List.of(milestone.sellerWeighing().evidenceFileId()), now);
        breachCases.insert(opened);
        events.breachReported(opened);
        events.breachNoticeRequested(contract, opened);
        log.info("event=shortfall_case_opened contractId={} milestoneId={} breachCaseId={} committedKg={} missingKg={}",
                contract.getContractId().value(), milestone.milestoneId(), opened.breachCaseId(),
                committed.toPlainString(), missing.toPlainString());
    }
}
