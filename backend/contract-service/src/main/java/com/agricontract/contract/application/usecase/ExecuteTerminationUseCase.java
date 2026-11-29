package com.agricontract.contract.application.usecase;

import com.agricontract.calendar.VietnamBusinessDays;
import com.agricontract.contract.application.dto.ExecuteTerminationCommand;
import com.agricontract.contract.application.exception.ContractNotFoundException;
import com.agricontract.contract.application.exception.IdempotencyKeyReusedException;
import com.agricontract.contract.application.port.IdempotencyStore;
import com.agricontract.contract.application.port.TransactionRunner;
import com.agricontract.contract.application.service.TerminationRecorder;
import com.agricontract.contract.domain.exception.UnauthorizedContractAccessException;
import com.agricontract.contract.domain.model.Contract;
import com.agricontract.contract.domain.model.consent.SignerRole;
import com.agricontract.contract.domain.model.milestone.Milestone;
import com.agricontract.contract.domain.model.remedy.RemedyDecision;
import com.agricontract.contract.domain.model.remedy.RemedyFundType;
import com.agricontract.contract.domain.model.termination.TerminationCalculator;
import com.agricontract.contract.domain.model.termination.TerminationGuard;
import com.agricontract.contract.domain.model.termination.TerminationRights;
import com.agricontract.contract.domain.model.terms.CanonicalTerms;
import com.agricontract.contract.domain.model.vo.ContractId;
import com.agricontract.contract.domain.repository.ContractRepository;
import com.agricontract.contract.domain.repository.MilestoneRepository;
import com.agricontract.contract.domain.repository.RemedyDecisionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class ExecuteTerminationUseCase {
    private final ContractRepository contracts;
    private final MilestoneRepository milestones;
    private final RemedyDecisionRepository decisions;
    private final IdempotencyStore keys;
    private final TransactionRunner transactions;
    private final TerminationRecorder recorder;
    private final VietnamBusinessDays calendar;
    private final Clock clock;

    public void execute(ExecuteTerminationCommand command) {
        transactions.inTransaction(() -> {
            String id = command.contractId();
            Contract contract = contracts.findByIdForUpdate(new ContractId(id))
                    .orElseThrow(() -> new ContractNotFoundException(id));
            SignerRole caller = contract.roleOf(command.actorId()).orElseThrow(() ->
                    new UnauthorizedContractAccessException("Only a party of this contract may terminate it."));
            String hash = CanonicalTerms.sha256(id + "|" + command.attributionDecisionId() + "|" + command.breachCaseId());
            var outcome = keys.claim(command.actorId(), "EXECUTE_TERMINATION", command.idempotencyKey(), hash);
            if (outcome == IdempotencyStore.Outcome.CONFLICT) {
                throw new IdempotencyKeyReusedException();
            }
            if (outcome == IdempotencyStore.Outcome.REPLAY) {
                return;
            }
            Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
            List<Milestone> all = milestones.findByContractId(id);
            TerminationGuard.requireOperating(contract);
            var rights = new TerminationRights(decisions.findCurrentFaults(id), all, calendar, now);
            RemedyDecision basis = rights.requireBasis(command.attributionDecisionId(), command.breachCaseId(), caller);
            TerminationGuard.requireTerminable(contract, all);
            var deposits = new TerminationCalculator.Deposits(decisions.depositForfeited(id, RemedyFundType.BUYER_DEPOSIT),
                    decisions.depositForfeited(id, RemedyFundType.SELLER_DEPOSIT));
            var calculator = new TerminationCalculator(() -> UUID.randomUUID().toString());
            recorder.record(contract, calculator.forBreach(id, contract.getCoffeeTerms().snapshot(), deposits,
                    all, basis, basis.breachCaseId(), caller, now, decisions.adjudicatedMilestones(id)), now);
        });
    }
}
