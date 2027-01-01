package com.agricontract.contract.application.port;

import com.agricontract.contract.domain.model.Contract;
import com.agricontract.contract.domain.model.activation.ActivationRecovery;
import com.agricontract.contract.domain.model.breach.BreachCase;
import com.agricontract.contract.domain.model.consent.SignerRole;
import com.agricontract.contract.domain.model.inspection.InspectionRequestReason;
import com.agricontract.contract.domain.model.milestone.Milestone;
import com.agricontract.contract.domain.model.milestone.SellerWeighDeclaration;
import com.agricontract.contract.domain.model.remedy.RemedyDecision;
import com.agricontract.contract.domain.model.replacement.ReplacementProposal;
import com.agricontract.contract.domain.model.termination.ContractTermination;
import com.agricontract.contract.domain.model.termination.MutualTerminationProposal;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * Canonical contract events (golden-flow-events.yaml), written to the event outbox. Must be called inside the
 * transaction that makes the change, so the event exists exactly when the change commits.
 */
public interface ContractEventPublisher {

    /** contract.created, once, by the create that persisted the OFFERED contract after its reservation (#232). */
    void contractCreated(Contract contract, Instant createdAt);

    /** contract.signed, once, by the verify that made the contract SIGNED; signedAt is the second signature. */
    void contractSigned(Contract contract, Instant signedAt);

    /**
     * notification.contract_anchor_requested (#360): the "contract signed" email to both parties, with the signed
     * terms and their hash. Written next to contract.signed, which notification-service does not consume.
     */
    void contractAnchorRequested(Contract contract, Instant signedAt);

    /**
     * contract.activated (#103): product-service's hard inventory commit. correlationId continues the activation
     * chain; causationId is the escrow.deposit_locked that activated the contract.
     */
    void contractActivated(Contract contract, Instant activatedAt, String correlationId, String causationId);

    /**
     * notification.contract_activation_failed_requested (#234, D42): both parties learn that the deposits could not be
     * locked, what they can do next and from when one party's cancel request is enough.
     */
    void contractActivationFailedRequested(Contract contract, ActivationRecovery recovery, String buyerDepositState,
                                           String sellerDepositState, String correlationId, String causationId);

    /** contract.deposit_lock_retry_requested (D42): OPERATOR asks escrow to lock the failed legs again. */
    void milestoneFundingRetryRequested(Contract contract, Milestone milestone, String operatorUserId, Instant at);

    void depositLockRetryRequested(Contract contract, String operatorUserId, Instant requestedAt);

    /**
     * contract.remedy_retry_requested (D93): OPERATOR asks escrow to resend every FAILED remedy leg of the contract.
     */
    void remedyRetryRequested(Contract contract, String operatorUserId, Instant requestedAt);

    /**
     * contract.settled (D93): the contract is SETTLED because escrow cleared its lock for the pending final decision.
     * Lifecycle and reputation history only, never money. causationId is the escrow.contract_lock_cleared.
     */
    void contractSettled(Contract contract, Instant settledAt, String correlationId, String causationId);

    /**
     * contract.terminated after escrow.contract_lock_cleared named the termination decision (D93, D105): lifecycle,
     * audit and analytics, and the stock product-service gives back to the listing (#820). The contract is already
     * TERMINATED.
     *
     * @param undeliveredQuantity kg of the abandoned milestones, null when there is none
     */
    void contractTerminated(Contract contract, ContractTermination termination, RemedyDecision decision,
                            BigDecimal undeliveredQuantity, Instant terminatedAt, String correlationId,
                            String causationId);

    /**
     * notification.contract_terminated_requested for a decided termination (D105): both parties, with all the money it
     * moved, the legs of {@code decision} (the deposits) then of {@code milestoneRefunds}.
     */
    void contractTerminatedNoticeRequested(Contract contract, ContractTermination termination,
                                           RemedyDecision decision, List<RemedyDecision> milestoneRefunds,
                                           Instant terminatedAt, String correlationId, String causationId);

    /**
     * contract.activation_refund_requested (D42), with SIGNED → ACTIVATION_REFUND_PENDING: escrow returns the locked
     * deposits. trigger is BOTH_PARTIES or ONE_PARTY_AFTER_WINDOW.
     */
    void activationRefundRequested(Contract contract, List<SignerRole> requestedBy, String trigger, Instant at);

    /** notification.activation_cancel_requested (D42): the other party learns of the request and of the window. */
    void activationCancelRequested(Contract contract, SignerRole requestedBy, Instant oneSidedCancelAllowedFrom,
                                   Instant at);

    /** contract.activation_failed: terminal ACTIVATION_FAILED, product-service releases the reservation. */
    void contractActivationFailed(Contract contract, Instant failedAt, String correlationId, String causationId);

    /** contract.withdrawn (#233): product-service releases the reservation of an offer withdrawn before signing. */
    void contractWithdrawn(Contract contract, Instant withdrawnAt);

    /**
     * contract.terminated with terminationType WITHDRAW_OFFER (#233): lifecycle for audit and analytics only, never
     * money. Published at once, unlike other terminations: nothing is locked before SIGNED, so lock = 0 by
     * construction.
     */
    /** requestedBy null: the system withdrew a lapsed replacement draft (D128). */
    void offerWithdrawnTerminated(Contract contract, SignerRole requestedBy, Instant withdrawnAt);

    /** notification.contract_terminated_requested, WITHDRAW_OFFER (#233): emails the other party. */
    void offerWithdrawnNoticeRequested(Contract contract, SignerRole requestedBy, Instant withdrawnAt);

    /**
     * milestone.funding_requested (D63): escrow locks exactly the milestone's batchAmount from the buyer. Written once
     * per milestone, by the activation or by the daily schedule (D64).
     */
    void milestoneFundingRequested(Contract contract, Milestone milestone, String correlationId, String causationId);

    /**
     * milestone.seller_weighed (D71-D75): written for every declaration, the first and each correction, with its
     * declarationNumber. The highest number is the declaration in force.
     */
    void milestoneSellerWeighed(Contract contract, Milestone milestone, SellerWeighDeclaration declaration);

    /** milestone.buyer_received (D76): the milestone is BUYER_RECEIVED and holds the receipt; starts the confirm window. */
    void milestoneBuyerReceived(Contract contract, Milestone milestone);

    /**
     * milestone.settled (D77): the milestone is SETTLED and holds its settlement; escrow releases actualAmount to the
     * seller and returns the rest of lockedAmount to the buyer.
     */
    void milestoneSettled(Contract contract, Milestone milestone);

    /** milestone.buyer_confirmed (D78): confirmedBy is BUYER, or SYSTEM_TIMEOUT when the confirm window passed. */
    void milestoneBuyerConfirmed(Contract contract, Milestone milestone, String confirmedBy);

    /** milestone.force_majeure_claimed (D127): the seller filed a claim; the id is the claim's BreachCase id. */
    void forceMajeureClaimed(com.agricontract.contract.domain.model.forcemajeure.ForceMajeureClaim claim);

    /** milestone.force_majeure_resolved (D127): once per claim, when its decision is final. */
    void forceMajeureResolved(com.agricontract.contract.domain.model.forcemajeure.ForceMajeureClaim claim, Instant at);

    /** breach.reported (D80): the allegation opened by the contest step; audit only, never money or reputation. */
    void breachReported(BreachCase breachCase);

    /**
     * inspection.level1_5_requested (D80, D82; D77 for MANDATORY_INSPECTION). initiatedByActorId is the seller who
     * contested, or null when the system asks (a silent QUALITY flag, a mandatory inspection).
     */
    void inspectionLevel15Requested(Contract contract, Milestone milestone, InspectionRequestReason reason,
                                    String initiatedByActorId, Instant at);

    /**
     * inspection.level1_5_cancelled (D57, D92): the dispute ended by a concession or an agreed settlement while a Level
     * 1.5 request was pending; reason DISPUTE_CONCEDED or DISPUTE_SETTLED.
     */
    void inspectionLevel15Cancelled(Contract contract, Milestone milestone, String reason, Instant at);

    /**
     * milestone.dispute_resolved (D82): the QUANTITY flag settled on the buyer's weight because the seller was silent;
     * resolutionFavors BUYER.
     */
    default void milestoneDisputeResolvedForBuyer(Contract contract, Milestone milestone) {
        milestoneDisputeResolved(contract, milestone, SignerRole.BUYER);
    }

    /**
     * milestone.dispute_resolved (D82, #137): the dispute ended with the milestone SETTLED; resolutionFavors is the
     * prevailing role. The milestone must be SETTLED.
     */
    void milestoneDisputeResolved(Contract contract, Milestone milestone, SignerRole resolutionFavors);

    /**
     * remedy.finalized (#137): the sole trigger of the remedy money legs and of the reputation lock. Written when the
     * RemedyDecision becomes FINALIZED, in that transaction, once.
     */
    void remedyFinalized(Contract contract, RemedyDecision decision, Instant at);

    // ---- notification commands of BF-04 (D96), each written in the transaction of the change it reports ----

    /**
     * notification.milestone_status_requested: the recipients come from {@code status}; deadline is the UTC deadline
     * of the action asked for (FLAGGED: the seller response window), null when none.
     */
    void milestoneStatusRequested(Contract contract, Milestone milestone, MilestoneStatusMail status, Instant deadline,
                                  Instant at);

    /** notification.breach_notice_requested: a BreachCase was opened; both parties are told, the formal notice. */
    void breachNoticeRequested(Contract contract, BreachCase breachCase);

    /** notification.remedy_finalized_requested: next to every remedy.finalized, the same decision, to both parties. */
    void remedyFinalizedRequested(Contract contract, RemedyDecision decision, Instant at);

    /**
     * remedy.finalized of a termination's contract-level decision (D105): attributionDecisionId and breachCaseId from
     * the termination's basis, affectedMilestoneIds the abandoned milestones.
     */
    void remedyFinalized(Contract contract, RemedyDecision decision, ContractTermination termination, Instant at);

    /** notification.remedy_finalized_requested of a termination's contract-level decision (D105). */
    void remedyFinalizedRequested(Contract contract, RemedyDecision decision, ContractTermination termination,
                                  Instant at);

    /** notification.contract_offer_received_requested, NEW_OFFER (D147): the buyer's offer, to the seller. */
    void offerReceivedRequested(Contract contract, Instant offeredAt);

    /**
     * New terms saved by a party (#909): contract.terms_revised for the contract's conversation, and
     * notification.contract_offer_received_requested TERMS_REVISED (D147) to the other party.
     */
    void termsRevised(Contract contract, SignerRole revisedBy, Instant revisedAt);

    /**
     * notification.contract_signature_recorded_requested (D147): the first signature only, to the party that has not
     * signed; the second one is covered by contract_anchor_requested.
     */
    void firstSignatureRecordedRequested(Contract contract, SignerRole signedBy, Instant signedAt);

    /** notification.contract_activated_requested (D147): to both parties, with contract.activated. */
    void contractActivatedRequested(Contract contract, String firstMilestoneId, Instant activatedAt,
                                    String correlationId, String causationId);

    /** notification.mutual_termination_proposed_requested (D105): to the other party only. */
    void mutualTerminationProposedRequested(Contract contract, MutualTerminationProposal proposal);

    /**
     * notification.mutual_replacement_proposed_requested (D128, #826): to the other party only, about the contract that
     * would be replaced.
     */
    void mutualReplacementProposedRequested(Contract contract, ReplacementProposal proposal);

    /**
     * notification.milestone_funding_status_requested. operatorEmail is added as an OPERATOR recipient when the status
     * asks for it and it is not null.
     */
    void milestoneFundingStatusRequested(Contract contract, Milestone milestone, FundingStatusMail status,
                                         Instant deadline, String reason, String operatorEmail, Instant at);
}
