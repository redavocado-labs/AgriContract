package com.agricontract.contract.application.service;

import com.agricontract.contract.application.port.ContractEventPublisher;
import com.agricontract.contract.application.port.TransactionRunner;
import com.agricontract.contract.domain.model.Contract;
import com.agricontract.contract.domain.model.milestone.Milestone;
import com.agricontract.contract.domain.model.remedy.DeliveryBreachRemedies;
import com.agricontract.contract.domain.model.remedy.RemedyDecision;
import com.agricontract.contract.domain.model.remedy.RemedyStatus;
import com.agricontract.contract.domain.repository.MilestoneRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Instant;

/**
 * What happens when the RemedyDecision of a #240 case is FINALIZED (D125). A decision that pays the milestone out
 * (NON_DELIVERY, FAILURE_TO_RECEIVE) settles it on its MILESTONE_PAYMENT legs; a SHORTFALL penalty or a reputation-only
 * decision leaves the milestone as it is. remedy.finalized and its notification are written, then a last milestone
 * completes the contract (#238), which a SHORTFALL case still waiting held back. Runs inside the caller's transaction,
 * under the contract, case and milestone row locks.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DeliveryBreachSettlement {
    private final MilestoneRepository milestones;
    private final ContractEventPublisher events;
    private final TransactionRunner transactions;
    private final ContractCompletion completion;

    public void settleAndPublish(Contract contract, RemedyDecision finalized, Milestone milestone, Instant now) {
        transactions.requireTransaction();
        if (finalized.status() != RemedyStatus.FINALIZED) {
            throw new IllegalStateException("Remedy decision " + finalized.remedyDecisionId() + " is not FINALIZED");
        }
        if (DeliveryBreachRemedies.settlesMilestone(finalized)) {
            var billable = milestone.sellerWeighing() == null || finalized.sellerPayment().value().signum() == 0
                    ? java.math.BigDecimal.ZERO : milestone.sellerWeighing().declaredWeight();
            milestone.settleByBreachDecision(billable, finalized.sellerPayment(), finalized.buyerRefund(), now);
            milestones.update(milestone);
        }
        events.remedyFinalized(contract, finalized, now);
        events.remedyFinalizedRequested(contract, finalized, now);
        log.info("event=delivery_breach_finalized contractId={} remedyDecisionId={} milestoneId={} reason={}"
                        + " finalBreachingRole={} legs={}", contract.getContractId().value(),
                finalized.remedyDecisionId(), milestone.milestoneId(), finalized.breachReasonCode(),
                finalized.finalBreachingRole(), finalized.legs().size());
        completion.afterSettled(contract, now);
    }

    /** A #240 case ended with nothing to pay: the contract completes if every milestone is SETTLED. */
    public void completeIfDone(Contract contract, Instant now) {
        transactions.requireTransaction();
        completion.afterSettled(contract, now);
    }
}
