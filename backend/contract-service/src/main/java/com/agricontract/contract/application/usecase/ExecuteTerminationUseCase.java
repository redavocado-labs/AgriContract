package com.agricontract.contract.application.usecase;

import com.agricontract.calendar.VietnamBusinessDays;
import com.agricontract.contract.application.dto.SignChallengeView;
import com.agricontract.contract.application.dto.TerminationCommands;
import com.agricontract.contract.application.exception.ContractNotFoundException;
import com.agricontract.contract.application.service.TerminationConsent;
import com.agricontract.contract.application.service.TerminationRecorder;
import com.agricontract.contract.domain.exception.UnauthorizedContractAccessException;
import com.agricontract.contract.domain.model.Contract;
import com.agricontract.contract.domain.model.consent.ConsentActionType;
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

/**
 * TERMINATION_FOR_BREACH (D105, milestone-escrow 6.3.3): the injured party ends the contract on a final fault decision.
 * D137: initiate takes the consent and mails a code bound to that decision, execute ends the contract with the code.
 * Both check the same rules.
 */
@Service
@RequiredArgsConstructor
public class ExecuteTerminationUseCase {
    private final ContractRepository contracts;
    private final MilestoneRepository milestones;
    private final RemedyDecisionRepository decisions;
    private final TerminationConsent consent;
    private final TerminationRecorder recorder;
    private final VietnamBusinessDays calendar;
    private final Clock clock;

    public SignChallengeView initiate(TerminationCommands.InitiateExecute command) {
        return consent.initiate(new TerminationConsent.Call(ConsentActionType.TERMINATE_FOR_BREACH,
                        command.actorId(), command.idempotencyKey(), CanonicalTerms.sha256(String.join("\n",
                        command.contractId(), command.attributionDecisionId(), "" + command.breachCaseId(),
                        command.consent().statementVersion(), command.consent().presentedContentHash()))),
                command.consent(), command.authTime(), () -> lock(command.contractId(), command.actorId()),
                party -> termination(party, command.attributionDecisionId(), command.breachCaseId()));
    }

    public void execute(TerminationCommands.Execute command) {
        consent.verify(new TerminationConsent.Call(ConsentActionType.TERMINATE_FOR_BREACH, command.actorId(),
                        command.idempotencyKey(), CanonicalTerms.sha256(String.join("\n", command.contractId(),
                        command.attributionDecisionId(), "" + command.breachCaseId(),
                        command.code().otpId().toString()))),
                command.code(), () -> lock(command.contractId(), command.actorId()),
                party -> termination(party, command.attributionDecisionId(), command.breachCaseId()));
    }

    private TerminationConsent.Ending termination(TerminationConsent.Party party, String attributionDecisionId,
                                                  String breachCaseId) {
        Contract contract = party.contract();
        String id = contract.getContractId().value();
        Instant now = clock.instant().truncatedTo(ChronoUnit.MICROS);
        List<Milestone> all = milestones.findByContractId(id);
        TerminationGuard.requireOperating(contract);
        var rights = new TerminationRights(decisions.findCurrentFaults(id), all, calendar, now);
        RemedyDecision basis = rights.requireBasis(attributionDecisionId, breachCaseId, party.role());
        TerminationGuard.requireTerminable(contract, all);
        return new TerminationConsent.Ending(basis.remedyDecisionId(), () -> {
            var deposits = new TerminationCalculator.Deposits(
                    decisions.depositForfeited(id, RemedyFundType.BUYER_DEPOSIT),
                    decisions.depositForfeited(id, RemedyFundType.SELLER_DEPOSIT));
            var calculator = new TerminationCalculator(() -> UUID.randomUUID().toString());
            recorder.record(contract, calculator.forBreach(id, contract.getCoffeeTerms().snapshot(), deposits,
                    all, basis, basis.breachCaseId(), party.role(), now, decisions.adjudicatedMilestones(id)), now);
        });
    }

    private TerminationConsent.Party lock(String contractId, String actorId) {
        Contract contract = contracts.findByIdForUpdate(new ContractId(contractId))
                .orElseThrow(() -> new ContractNotFoundException(contractId));
        return new TerminationConsent.Party(contract, contract.roleOf(actorId).orElseThrow(() ->
                new UnauthorizedContractAccessException("Only a party of this contract may terminate it.")));
    }
}
