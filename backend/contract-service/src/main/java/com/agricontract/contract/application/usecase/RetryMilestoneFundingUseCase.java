package com.agricontract.contract.application.usecase;

import com.agricontract.contract.application.exception.ContractNotFoundException;
import com.agricontract.contract.application.exception.IdempotencyKeyReusedException;
import com.agricontract.contract.application.exception.MilestoneNotFoundException;
import com.agricontract.contract.application.port.ContractEventPublisher;
import com.agricontract.contract.application.port.IdempotencyStore;
import com.agricontract.contract.application.port.TransactionRunner;
import com.agricontract.contract.domain.exception.ContractConflictException;
import com.agricontract.contract.domain.model.milestone.FundingStatus;
import com.agricontract.contract.domain.model.terms.CanonicalTerms;
import com.agricontract.contract.domain.model.vo.ContractId;
import com.agricontract.contract.domain.model.vo.ContractStatus;
import com.agricontract.contract.domain.repository.ContractRepository;
import com.agricontract.contract.domain.repository.MilestoneRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class RetryMilestoneFundingUseCase {
    private final ContractRepository contracts;
    private final MilestoneRepository milestones;
    private final ContractEventPublisher events;
    private final IdempotencyStore keys;
    private final TransactionRunner transactions;
    private final Clock clock;

    public void execute(String contractId, String milestoneId, String operatorId, UUID key) {
        transactions.inTransaction(() -> {
            var contract = contracts.findByIdForUpdate(new ContractId(contractId))
                    .orElseThrow(() -> new ContractNotFoundException(contractId));
            var milestone = milestones.findByIdForUpdate(milestoneId)
                    .filter(m -> m.contractId().equals(contractId))
                    .orElseThrow(() -> new MilestoneNotFoundException(contractId, milestoneId));
            var outcome = keys.claim(operatorId, "RETRY_MILESTONE_FUNDING", key,
                    CanonicalTerms.sha256(contractId + "|" + milestoneId));
            if (outcome == IdempotencyStore.Outcome.REPLAY) {
                return;
            }
            if (outcome == IdempotencyStore.Outcome.CONFLICT) {
                throw new IdempotencyKeyReusedException();
            }
            if (contract.getStatus() != ContractStatus.ACTIVE || contract.getPendingTerminalDecisionId() != null
                    || milestone.fundingStatus() != FundingStatus.FUNDING_FAILED
                    // D127: a milestone a force majeure approval ended needs no lock.
                    || milestone.status() == com.agricontract.contract.domain.model.milestone.MilestoneStatus.SETTLED) {
                throw new ContractConflictException("MILESTONE_FUNDING_NOT_RETRYABLE",
                        "Only failed funding on a running contract can be retried.");
            }
            milestone.retryFailedFunding();
            milestones.update(milestone);
            events.milestoneFundingRetryRequested(contract, milestone, operatorId,
                    clock.instant().truncatedTo(ChronoUnit.MICROS));
        });
    }
}
