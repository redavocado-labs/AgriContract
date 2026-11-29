package com.agricontract.contract.application.service;

import com.agricontract.contract.application.port.ContractEventPublisher;
import com.agricontract.contract.application.port.TransactionRunner;
import com.agricontract.contract.domain.model.Contract;
import com.agricontract.contract.domain.model.consent.SignerRole;
import com.agricontract.contract.domain.model.remedy.RemedyDecision;
import com.agricontract.contract.domain.model.remedy.RemedyFundType;
import com.agricontract.contract.domain.model.termination.TerminationCalculator;
import com.agricontract.contract.domain.model.vo.ContractId;
import com.agricontract.contract.domain.repository.ContractRepository;
import com.agricontract.contract.domain.repository.ContractTerminationRepository;
import com.agricontract.contract.domain.repository.MilestoneRepository;
import com.agricontract.contract.domain.repository.RemedyDecisionRepository;
import com.agricontract.contract.domain.repository.ReplacementProposalRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.UUID;

/**
 * D128, the signing side of a replacement draft. A draft is signable only while its proposal is open and confirmed.
 * Its second signature is the commit point: under the old contract's row lock (taken after the draft's), the old
 * contract is checked again ({@link ReplacementGuard}), leaves ACTIVE for REPLACEMENT_PENDING and gets the no-fault
 * refund of every lock (TerminationCalculator#replacement, as remedy.finalized), then waits in
 * SUPERSEDE_REFUND_PENDING. The draft stays SIGNED without contract.signed: escrow locks its deposits only once the old
 * contract is SUPERSEDED (CommitTerminalAfterLockClearedUseCase).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReplacementSigning {
    private final ContractRepository contracts;
    private final ReplacementProposalRepository proposals;
    private final ReplacementGuard guard;
    private final MilestoneRepository milestones;
    private final RemedyDecisionRepository remedyDecisions;
    private final ContractTerminationRepository terminations;
    private final ContractEventPublisher events;
    private final TransactionRunner transactions;

    /** 409 NOT_SIGNABLE when a replacement draft's proposal is not confirmed yet, lapsed or closed. */
    public void requireSignable(Contract draft, Instant now) {
        if (!draft.isReplacementDraft()) {
            return;
        }
        requireSignable(proposals, draft, now);
    }

    /** The same check for a caller that has only the proposals (InitiateSignUseCase). */
    public static void requireSignable(ReplacementProposalRepository proposals, Contract draft, Instant now) {
        if (!draft.isReplacementDraft()) {
            return;
        }
        proposals.findByReplacementContractId(draft.getContractId().value())
                .orElseThrow(() -> new IllegalStateException("Replacement draft " + draft.getContractId().value()
                        + " has no proposal"))
                .requireSignable(now);
    }

    /**
     * Before the second signature of a draft: the old contract, row-locked, must still be replaceable. Returns it so
     * {@link #commit} works on the same locked aggregate.
     */
    public Contract lockReplaceable(Contract draft, Instant now) {
        transactions.requireTransaction();
        Contract old = contracts.findByIdForUpdate(new ContractId(draft.getReplacesContractId()))
                .orElseThrow(() -> new IllegalStateException("Draft " + draft.getContractId().value()
                        + " replaces unknown contract " + draft.getReplacesContractId()));
        guard.requireReplaceable(old, now);
        return old;
    }

    /** The draft just became SIGNED: start superseding the old contract, in the same transaction. */
    public void commit(Contract draft, Contract old, SignerRole signedBy, Instant now) {
        transactions.requireTransaction();
        String oldId = old.getContractId().value();
        old.beginReplacement(draft.getContractId().value());
        TerminationCalculator.Plan plan = new TerminationCalculator(() -> UUID.randomUUID().toString()).replacement(
                oldId, old.getCoffeeTerms().snapshot(),
                new TerminationCalculator.Deposits(
                        remedyDecisions.depositForfeited(oldId, RemedyFundType.BUYER_DEPOSIT),
                        remedyDecisions.depositForfeited(oldId, RemedyFundType.SELLER_DEPOSIT)),
                milestones.findByContractId(oldId), signedBy, now, remedyDecisions.adjudicatedMilestones(oldId));
        for (RemedyDecision refund : plan.milestoneRefunds()) {
            remedyDecisions.insert(refund);
            events.remedyFinalized(old, refund, now);
        }
        RemedyDecision decision = plan.contractDecision();
        remedyDecisions.insert(decision);
        terminations.insert(plan.termination());
        events.remedyFinalized(old, decision, plan.termination(), now);
        events.remedyFinalizedRequested(old, decision, plan.termination(), now);
        old.awaitSupersedeRefund(decision.remedyDecisionId());
        contracts.save(old);
        proposals.close(draft.getContractId().value(), now);
        log.info("event=replacement_committed contractId={} draftId={} signedBy={} remedyDecisionId={} refunds={}",
                oldId, draft.getContractId().value(), signedBy, decision.remedyDecisionId(),
                plan.milestoneRefunds().size());
    }
}
