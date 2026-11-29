package com.agricontract.contract.application.service;

import com.agricontract.contract.domain.exception.ContractConflictException;
import com.agricontract.contract.domain.model.Contract;
import com.agricontract.contract.domain.model.breach.BreachReasonCode;
import com.agricontract.contract.domain.model.termination.MutualTerminationRules;
import com.agricontract.contract.domain.model.termination.TerminationGuard;
import com.agricontract.contract.domain.repository.BreachCaseRepository;
import com.agricontract.contract.domain.repository.MilestoneRepository;
import com.agricontract.contract.domain.repository.MutualTerminationProposalRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;

/**
 * D128: when an ACTIVE contract may be replaced. Checked at propose, at confirm and again at the second signature of
 * the draft (the commit point), each time under the old contract's row lock. On top of the D105 termination guard
 * (ACTIVE, not ending, no milestone in delivery or funding in flight): no undecided breach case or force majeure claim,
 * and no open mutual termination proposal.
 */
@Service
@RequiredArgsConstructor
public class ReplacementGuard {
    private final MilestoneRepository milestones;
    private final BreachCaseRepository breachCases;
    private final MutualTerminationProposalRepository terminationProposals;

    public void requireReplaceable(Contract contract, Instant now) {
        String contractId = contract.getContractId().value();
        TerminationGuard.requireTerminable(contract, milestones.findByContractId(contractId));
        List<BreachReasonCode> undecided = breachCases.undecidedReasons(contractId);
        if (undecided.contains(BreachReasonCode.FORCE_MAJEURE)) {
            throw new ContractConflictException(ContractConflictException.FORCE_MAJEURE_PENDING,
                    "A force majeure claim on this contract is waiting for its decision; replace it afterwards.");
        }
        if (!undecided.isEmpty()) {
            throw new ContractConflictException(ContractConflictException.BREACH_CASE_ACTION_NOT_ALLOWED,
                    "A breach case on this contract (" + undecided.get(0) + ") is not decided yet; replace it"
                            + " afterwards.");
        }
        if (MutualTerminationRules.open(terminationProposals.findByContractId(contractId), now).isPresent()) {
            throw new ContractConflictException(ContractConflictException.MUTUAL_PROPOSAL_CONFLICT,
                    "A proposal to end this contract is open; it must lapse before a replacement.");
        }
    }
}
