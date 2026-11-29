package com.agricontract.contract.application.usecase;

import com.agricontract.contract.application.port.ContractEventPublisher;
import com.agricontract.contract.application.port.TransactionRunner;
import com.agricontract.contract.domain.model.breach.BreachReasonCode;
import com.agricontract.contract.domain.model.breach.DecisionSource;
import com.agricontract.contract.domain.model.consent.SignerRole;
import com.agricontract.contract.domain.model.milestone.FundingCure;
import com.agricontract.contract.domain.model.milestone.FundingStatus;
import com.agricontract.contract.domain.model.milestone.MilestoneStatus;
import com.agricontract.contract.domain.model.remedy.RemedyDecision;
import com.agricontract.contract.domain.model.remedy.RemedyStatus;
import com.agricontract.contract.domain.model.terms.VndAmount;
import com.agricontract.contract.domain.model.vo.ContractId;
import com.agricontract.contract.domain.model.vo.ContractStatus;
import com.agricontract.contract.domain.repository.ContractRepository;
import com.agricontract.contract.domain.repository.FundingCureRepository;
import com.agricontract.contract.domain.repository.MilestoneRepository;
import com.agricontract.contract.domain.repository.RemedyDecisionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class ExpireFundingCuresUseCase {
    private static final VndAmount ZERO = VndAmount.parse("0.00");

    private final ContractRepository contracts;
    private final MilestoneRepository milestones;
    private final FundingCureRepository cures;
    private final RemedyDecisionRepository remedies;
    private final ContractEventPublisher events;
    private final TransactionRunner transactions;
    private final Clock clock;

    public void execute() {
        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        for (var candidate : cures.findDue(now, 100)) {
            try {
                transactions.inTransaction(() -> decide(candidate, now));
            } catch (RuntimeException e) {
                log.error("event=funding_cure_expiry_failed milestoneId={}", candidate.milestoneId(), e);
            }
        }
    }

    private void decide(FundingCureRepository.Candidate candidate, Instant now) {
        var contract = contracts.findByIdForUpdate(new ContractId(candidate.contractId())).orElse(null);
        if (contract == null || contract.getStatus() != ContractStatus.ACTIVE
                || contract.getPendingTerminalDecisionId() != null) {
            return;
        }
        var milestone = milestones.findByIdForUpdate(candidate.milestoneId()).orElse(null);
        if (milestone == null || milestone.status() == MilestoneStatus.SETTLED
                || milestone.fundingStatus() != FundingStatus.FUNDING_FAILED
                || !FundingCure.INSUFFICIENT_BALANCE.equals(milestone.lastFundingFailureReason())) {
            return;
        }
        var cure = cures.find(candidate.milestoneId()).filter(value -> value.due(now)).orElse(null);
        if (cure == null) {
            return;
        }
        int settled = (int) milestones.findByContractId(candidate.contractId()).stream()
                .filter(m -> m.status() == MilestoneStatus.SETTLED).count();
        // There is no locked batch to distribute. Any contract termination is a later decision by the injured party.
        var decision = new RemedyDecision(UUID.randomUUID().toString(), candidate.contractId(), null, milestone.milestoneId(), RemedyStatus.FINALIZED,
                SignerRole.BUYER, BreachReasonCode.FUNDING_FAILURE, null, DecisionSource.SYSTEM,
                ZERO, ZERO, settled, List.of(), now, now);
        remedies.insert(decision);
        events.remedyFinalized(contract, decision, now);
        events.remedyFinalizedRequested(contract, decision, now);
        cures.save(candidate.milestoneId(), cure.decided(now));
    }
}
