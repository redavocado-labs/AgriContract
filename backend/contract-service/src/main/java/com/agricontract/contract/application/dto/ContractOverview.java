package com.agricontract.contract.application.dto;

import com.agricontract.contract.application.dto.MilestoneGuideViews.StepType;
import com.agricontract.contract.application.dto.MilestoneGuideViews.WaitingOn;
import com.agricontract.contract.domain.model.consent.SignerRole;
import com.agricontract.contract.domain.model.terms.VndAmount;

import java.time.Instant;
import java.util.List;

/**
 * What a contract list and header show (#1051).
 *
 * @param nextStep         null when nothing is pending
 * @param endReason        null while the contract runs, for a normal settlement, and when nothing recorded it
 * @param listingAvailable null when not asked (a list, a running contract) or when product-service did not answer
 */
public record ContractOverview(String productName, String buyerOrgName, String sellerOrgName, Instant createdAt,
                               Instant updatedAt, VndAmount total, VndAmount buyerDeposit, VndAmount sellerDeposit,
                               List<Action> availableActions, NextStep nextStep, List<SignedBy> signedBy,
                               EndReason endReason, Instant endedAt, Boolean listingAvailable) {

    /** ContractResponse.availableActions a party can have; RETRY_DEPOSIT_LOCK is OPERATOR's and comes with #1053. */
    public enum Action {
        EDIT_TERMS, SIGN, WITHDRAW, CANCEL_ACTIVATION, PROPOSE_TERMINATION, CONFIRM_TERMINATION, TERMINATE_FOR_BREACH,
        PROPOSE_REPLACEMENT, CONFIRM_REPLACEMENT
    }

    /** milestoneId is null when the step is about the contract itself. */
    public record NextStep(WaitingOn waitingOn, StepType type, Instant dueAt, String milestoneId) {
    }

    public record SignedBy(SignerRole role, Instant signedAt) {
    }

    public enum EndReason {
        WITHDRAWN_BY_BUYER, WITHDRAWN_BY_SELLER, OFFER_EXPIRED, MUTUAL_TERMINATION, TERMINATION_FOR_BREACH,
        MUTUAL_REPLACEMENT, ACTIVATION_FAILED
    }

    public ContractOverview withListingAvailable(Boolean available) {
        return new ContractOverview(productName, buyerOrgName, sellerOrgName, createdAt, updatedAt, total,
                buyerDeposit, sellerDeposit, availableActions, nextStep, signedBy, endReason, endedAt, available);
    }
}
