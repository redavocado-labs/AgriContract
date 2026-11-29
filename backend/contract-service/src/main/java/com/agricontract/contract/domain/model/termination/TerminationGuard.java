package com.agricontract.contract.domain.model.termination;

import com.agricontract.contract.domain.exception.ContractConflictException;
import com.agricontract.contract.domain.model.Contract;
import com.agricontract.contract.domain.model.milestone.FundingStatus;
import com.agricontract.contract.domain.model.milestone.Milestone;
import com.agricontract.contract.domain.model.milestone.MilestoneStatus;
import com.agricontract.contract.domain.model.vo.ContractStatus;

import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * D105: when a contract may be terminated at all, for both mutual termination and termination for breach. ACTIVE,
 * not already waiting for a terminal decision, and no milestone in delivery: weighed but not SETTLED (receipt, flag,
 * contest, force majeure review included) or with its funding lock in flight. A milestone funded but not weighed does
 * not block: its batch goes back to the buyer.
 */
public final class TerminationGuard {
    /** From the seller's weigh to SETTLED: goods have left the seller, the milestone must finish its own way. */
    public static final Set<MilestoneStatus> IN_DELIVERY = Set.of(MilestoneStatus.SELLER_WEIGHED,
            MilestoneStatus.BUYER_RECEIVED, MilestoneStatus.AWAITING_SELLER_RESPONSE, MilestoneStatus.CONTESTED,
            MilestoneStatus.FORCE_MAJEURE_PENDING_REVIEW);

    private TerminationGuard() {
    }

    public static void requireTerminable(Contract contract, List<Milestone> milestones) {
        requireOperating(contract);
        if (contract.getStatus() != ContractStatus.ACTIVE) {
            throw new ContractConflictException(ContractConflictException.NOT_TERMINABLE,
                    "The contract is " + contract.getStatus() + "; termination requires an ACTIVE coffee contract.");
        }
        Optional<Milestone> busy = inDelivery(milestones);
        if (busy.isPresent()) {
            throw new ContractConflictException(ContractConflictException.DELIVERY_IN_PROGRESS,
                    "Milestone " + busy.get().milestoneIndex() + " is in delivery (" + busy.get().status() + ", funding "
                            + busy.get().fundingStatus() + "); it must settle before the contract can be terminated.");
        }
        if (contract.getCoffeeTerms() == null) {
            throw new ContractConflictException(ContractConflictException.LEGACY_TERMS,
                    "Termination requires signed coffee terms.");
        }
    }

    /** 409 CONTRACT_TERMINATING while the contract waits for the money of a terminal decision (D93, D105). */
    public static void requireOperating(Contract contract) {
        if (contract.getPendingTerminalDecisionId() != null && contract.getStatus() == ContractStatus.ACTIVE) {
            throw new ContractConflictException(ContractConflictException.TERMINATING,
                    "The contract is ending and waits for its money to be returned; nothing can change on it.");
        }
    }

    /** The first milestone that holds a termination back, if any. */
    public static Optional<Milestone> inDelivery(List<Milestone> milestones) {
        return milestones.stream()
                .filter(m -> IN_DELIVERY.contains(m.status()) || m.fundingStatus() == FundingStatus.FUNDING_PENDING)
                .findFirst();
    }
}
