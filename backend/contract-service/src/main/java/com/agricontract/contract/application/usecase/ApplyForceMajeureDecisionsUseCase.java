package com.agricontract.contract.application.usecase;

import com.agricontract.contract.application.port.TransactionRunner;
import com.agricontract.contract.application.service.ForceMajeureOutcome;
import com.agricontract.contract.domain.model.Contract;
import com.agricontract.contract.domain.model.breach.BreachCase;
import com.agricontract.contract.domain.model.forcemajeure.ForceMajeureClaim;
import com.agricontract.contract.domain.model.vo.ContractId;
import com.agricontract.contract.domain.repository.BreachCaseRepository;
import com.agricontract.contract.domain.repository.ContractRepository;
import com.agricontract.contract.domain.repository.ForceMajeureClaimRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

/**
 * D127: applies the final force majeure decisions that could not take effect when they became final (a total loss
 * while the milestone's funding lock was still in flight). Each claim in its own transaction under the contract lock,
 * then the claim's case lock; one failing claim does not stop the next.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ApplyForceMajeureDecisionsUseCase {
    private static final int BATCH = 100;

    private final ForceMajeureClaimRepository claims;
    private final ContractRepository contracts;
    private final BreachCaseRepository breachCases;
    private final ForceMajeureOutcome outcome;
    private final TransactionRunner transactions;
    private final Clock clock;

    /** Returns how many decisions took effect. */
    public int execute() {
        int applied = 0;
        for (String id : claims.findIdsFinalNotApplied(BATCH)) {
            try {
                if (Boolean.TRUE.equals(transactions.inTransaction(() -> applyOne(id)))) {
                    applied++;
                }
            } catch (RuntimeException e) {
                log.error("event=force_majeure_apply_failed forceMajeureClaimId={} reason={}", id, e.getMessage(), e);
            }
        }
        return applied;
    }

    private boolean applyOne(String claimId) {
        ForceMajeureClaim peek = claims.findById(claimId).orElse(null);
        if (peek == null) {
            return false;
        }
        Contract contract = contracts.findByIdForUpdate(new ContractId(peek.contractId())).orElseThrow();
        BreachCase claimCase = breachCases.findByIdForUpdate(claimId).orElseThrow();
        ForceMajeureClaim claim = claims.findById(claimId).orElseThrow();
        if (claim.appliedAt() != null) {
            return false;
        }
        return outcome.apply(contract, claimCase, claim, Instant.now(clock).truncatedTo(ChronoUnit.MICROS));
    }
}
