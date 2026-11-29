package com.agricontract.contract.application.service;

import com.agricontract.contract.application.port.ContractEventPublisher;
import com.agricontract.contract.application.port.TransactionRunner;
import com.agricontract.contract.domain.model.Contract;
import com.agricontract.contract.domain.model.remedy.RemedyDecision;
import com.agricontract.contract.domain.model.termination.TerminationCalculator;
import com.agricontract.contract.domain.model.vo.ContractStatus;
import com.agricontract.contract.domain.repository.ContractRepository;
import com.agricontract.contract.domain.repository.ContractTerminationRepository;
import com.agricontract.contract.domain.repository.RemedyDecisionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Instant;

/**
 * D105: stores a termination plan and starts its money, in the caller's transaction under the contract row lock. The
 * batch refunds and the contract-level decision go out as remedy.finalized (escrow moves the money), the parties get
 * the decision by mail, and the contract waits ACTIVE for escrow.contract_lock_cleared to name the contract-level
 * decision (D93); TERMINATED and contract.terminated come only then.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TerminationRecorder {
    private final ContractRepository contracts;
    private final RemedyDecisionRepository remedyDecisions;
    private final ContractTerminationRepository terminations;
    private final ContractEventPublisher events;
    private final TransactionRunner transactions;

    public void record(Contract contract, TerminationCalculator.Plan plan, Instant now) {
        transactions.requireTransaction();
        for (RemedyDecision refund : plan.milestoneRefunds()) {
            remedyDecisions.insert(refund);
            events.remedyFinalized(contract, refund, now);
        }
        RemedyDecision decision = plan.contractDecision();
        remedyDecisions.insert(decision);
        terminations.insert(plan.termination());
        events.remedyFinalized(contract, decision, plan.termination(), now);
        events.remedyFinalizedRequested(contract, decision, plan.termination(), now);
        contract.awaitTerminal(decision.remedyDecisionId(), ContractStatus.TERMINATED);
        contracts.save(contract);
        log.info("event=termination_decided contractId={} terminationType={} remedyDecisionId={} refunds={}"
                        + " abandoned={} penalty={} penaltyDebt={}", contract.getContractId().value(),
                plan.termination().terminationType(), decision.remedyDecisionId(), plan.milestoneRefunds().size(),
                plan.termination().affectedMilestoneIds().size(), decision.penaltyAmount().wire(),
                decision.penaltyDebtAmount().wire());
    }
}
