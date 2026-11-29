package com.agricontract.contract.application.usecase;

import com.agricontract.calendar.VietnamBusinessDays;
import com.agricontract.contract.application.dto.MutualTerminationCommand;
import com.agricontract.contract.application.exception.ContractNotFoundException;
import com.agricontract.contract.application.exception.IdempotencyKeyReusedException;
import com.agricontract.contract.application.port.ContractEventPublisher;
import com.agricontract.contract.application.port.IdempotencyStore;
import com.agricontract.contract.application.port.TransactionRunner;
import com.agricontract.contract.application.service.TerminationRecorder;
import com.agricontract.contract.domain.exception.UnauthorizedContractAccessException;
import com.agricontract.contract.domain.model.Contract;
import com.agricontract.contract.domain.model.consent.SignerRole;
import com.agricontract.contract.domain.model.milestone.Milestone;
import com.agricontract.contract.domain.model.remedy.RemedyFundType;
import com.agricontract.contract.domain.model.termination.MutualTerminationProposal;
import com.agricontract.contract.domain.model.termination.MutualTerminationRules;
import com.agricontract.contract.domain.model.termination.TerminationCalculator;
import com.agricontract.contract.domain.model.termination.TerminationGuard;
import com.agricontract.contract.domain.model.terms.CanonicalTerms;
import com.agricontract.contract.domain.model.vo.ContractId;
import com.agricontract.contract.domain.repository.ContractRepository;
import com.agricontract.contract.domain.repository.MilestoneRepository;
import com.agricontract.contract.domain.repository.MutualTerminationProposalRepository;
import com.agricontract.contract.domain.repository.RemedyDecisionRepository;
import com.agricontract.contract.domain.repository.ReplacementProposalRepository;
import com.agricontract.contract.domain.exception.ContractConflictException;
import com.agricontract.contract.domain.model.replacement.ReplacementRules;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * MUTUAL_TERMINATION (D105, milestone-escrow 6.5): one party proposes, the other confirms within 3 Vietnam business
 * days. Each runs in one transaction under the contract row lock, so a proposal and a confirmation (or two proposals)
 * of one contract never interleave. Order of refusals: 404 unknown contract, 403 not a party, idempotency, then 409
 * (terminating, not ACTIVE, milestone in delivery, then the proposal rules).
 *
 * <p>Confirm records a no-fault termination: deposits back to their owners, every funded but not weighed batch back
 * to the buyer, no penalty, no reputation. The contract stays ACTIVE until escrow clears the lock (D93).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MutualTerminationUseCases {
    static final String PROPOSE = "PROPOSE_MUTUAL_TERMINATION";
    static final String CONFIRM = "CONFIRM_MUTUAL_TERMINATION";

    private final ContractRepository contracts;
    private final MilestoneRepository milestones;
    private final MutualTerminationProposalRepository proposals;
    private final ReplacementProposalRepository replacements;
    private final RemedyDecisionRepository remedyDecisions;
    private final TerminationRecorder recorder;
    private final IdempotencyStore idempotencyStore;
    private final ContractEventPublisher events;
    private final TransactionRunner transactions;
    private final VietnamBusinessDays calendar;
    private final Clock clock;

    public void propose(MutualTerminationCommand command) {
        transactions.inTransaction(() -> {
            Contract contract = lock(command);
            SignerRole role = party(contract, command);
            if (!firstTime(command, PROPOSE)) {
                return;
            }
            Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
            TerminationGuard.requireTerminable(contract, milestones.findByContractId(command.contractId()));
            requireNoOpenReplacement(command.contractId(), now);
            List<MutualTerminationProposal> all = proposals.findByContractId(command.contractId());
            Optional<Integer> number = MutualTerminationRules.nextProposalNumber(role, all, now);
            if (number.isEmpty()) {
                log.info("event=mutual_termination_proposal_repeated contractId={} party={}", command.contractId(),
                        role);
                return;
            }
            MutualTerminationProposal proposal = new MutualTerminationProposal(UUID.randomUUID().toString(),
                    command.contractId(), role, now,
                    calendar.deadline(now, MutualTerminationProposal.VALID_BUSINESS_DAYS), number.get(), null);
            proposals.insert(proposal);
            events.mutualTerminationProposedRequested(contract, proposal);
            log.info("event=mutual_termination_proposed contractId={} party={} number={} expiresAt={}",
                    command.contractId(), role, proposal.proposalNumber(), proposal.expiresAt());
        });
    }

    public void confirm(MutualTerminationCommand command) {
        transactions.inTransaction(() -> {
            Contract contract = lock(command);
            SignerRole role = party(contract, command);
            if (!firstTime(command, CONFIRM)) {
                return;
            }
            Instant now = Instant.now(clock).truncatedTo(ChronoUnit.MICROS);
            List<Milestone> all = milestones.findByContractId(command.contractId());
            TerminationGuard.requireTerminable(contract, all);
            requireNoOpenReplacement(command.contractId(), now);
            MutualTerminationProposal proposal = MutualTerminationRules.confirmable(role,
                    proposals.findByContractId(command.contractId()), now);
            proposals.markConfirmed(proposal.confirmed(now));
            TerminationCalculator.Plan plan = new TerminationCalculator(() -> UUID.randomUUID().toString()).mutual(
                    command.contractId(), contract.getCoffeeTerms().snapshot(),
                    new TerminationCalculator.Deposits(
                            remedyDecisions.depositForfeited(command.contractId(), RemedyFundType.BUYER_DEPOSIT),
                            remedyDecisions.depositForfeited(command.contractId(), RemedyFundType.SELLER_DEPOSIT)),
                    all, role, now, remedyDecisions.adjudicatedMilestones(command.contractId()));
            recorder.record(contract, plan, now);
            log.info("event=mutual_termination_confirmed contractId={} party={} proposalId={}", command.contractId(),
                    role, proposal.proposalId());
        });
    }

    /** D128: a replacement proposal and a mutual termination never run side by side. */
    private void requireNoOpenReplacement(String contractId, Instant now) {
        if (ReplacementRules.open(replacements.findByContractId(contractId), now).isPresent()) {
            throw new ContractConflictException(ContractConflictException.MUTUAL_PROPOSAL_CONFLICT,
                    "A proposal to replace this contract is open; it must lapse before ending the contract.");
        }
    }

    private Contract lock(MutualTerminationCommand command) {
        return contracts.findByIdForUpdate(new ContractId(command.contractId()))
                .orElseThrow(() -> new ContractNotFoundException(command.contractId()));
    }

    private static SignerRole party(Contract contract, MutualTerminationCommand command) {
        return contract.roleOf(command.actorId()).orElseThrow(() ->
                new UnauthorizedContractAccessException("This user is not a party of this contract."));
    }

    /** False for a replay of the same key (204, nothing written); a key reused with another request is 409. */
    private boolean firstTime(MutualTerminationCommand command, String operation) {
        IdempotencyStore.Outcome outcome = idempotencyStore.claim(command.actorId(), operation,
                command.idempotencyKey(), CanonicalTerms.sha256(command.contractId()));
        if (outcome == IdempotencyStore.Outcome.CONFLICT) {
            throw new IdempotencyKeyReusedException();
        }
        return outcome == IdempotencyStore.Outcome.FIRST;
    }
}
