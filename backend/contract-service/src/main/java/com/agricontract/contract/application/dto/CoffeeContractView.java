package com.agricontract.contract.application.dto;

import com.agricontract.contract.domain.model.Contract;
import com.agricontract.contract.domain.model.vo.ContractStatus;

import java.math.BigDecimal;

/** Phase 2 contract read model. termsJson is the stored canonical JSON, returned verbatim. */
public record CoffeeContractView(
        String contractId,
        String listingId,
        BigDecimal reservedQuantity,
        String buyerId,
        String sellerId,
        ContractStatus status,
        String termsJson,
        String signedContentHash,
        ActivationRecoveryView activationRecovery,
        java.util.List<MilestoneSummary> milestones,
        TerminalDecisionView terminalDecision, TerminationView termination, ReplacementView replacement,
        java.time.Instant offerExpiresAt, ContractOverview overview) {

    public CoffeeContractView {
        milestones = milestones == null ? java.util.List.of() : java.util.List.copyOf(milestones);
    }

    /** Without activation recovery, milestones or terminal decision: an offer, or a contract read before them. */
    public CoffeeContractView(String contractId, String listingId, BigDecimal reservedQuantity, String buyerId,
                              String sellerId, ContractStatus status, String termsJson, String signedContentHash) {
        this(contractId, listingId, reservedQuantity, buyerId, sellerId, status, termsJson, signedContentHash, null,
                null, null, null, null, null, null);
    }

    public CoffeeContractView withActivationRecovery(ActivationRecoveryView recovery) {
        return new CoffeeContractView(contractId, listingId, reservedQuantity, buyerId, sellerId, status, termsJson,
                signedContentHash, recovery, milestones, terminalDecision, termination, replacement,
                offerExpiresAt, overview);
    }

    /** D99: the contract's milestones in order and its final money decision, if any. */
    public CoffeeContractView withExecution(java.util.List<MilestoneSummary> summaries, TerminalDecisionView decision, TerminationView termination) {
        return new CoffeeContractView(contractId, listingId, reservedQuantity, buyerId, sellerId, status, termsJson,
                signedContentHash, activationRecovery, summaries, decision, termination, replacement,
                offerExpiresAt, overview);
    }

    /** D128 links and the open replacement proposal. */
    public CoffeeContractView withReplacement(ReplacementView view) {
        return new CoffeeContractView(contractId, listingId, reservedQuantity, buyerId, sellerId, status, termsJson,
                signedContentHash, activationRecovery, milestones, terminalDecision, termination, view,
                offerExpiresAt, overview);
    }

    /** #1051: names, money, whose turn it is and how it ended. */
    public CoffeeContractView withOverview(ContractOverview view) {
        return new CoffeeContractView(contractId, listingId, reservedQuantity, buyerId, sellerId, status, termsJson,
                signedContentHash, activationRecovery, milestones, terminalDecision, termination, replacement,
                offerExpiresAt, view);
    }

    public static CoffeeContractView from(Contract contract) {
        var terms = contract.getCoffeeTerms();
        return new CoffeeContractView(contract.getContractId().value(), contract.getListingId(),
                contract.getReservedQuantity(), contract.getBuyerId(), contract.getSellerId(), contract.getStatus(),
                terms.canonicalJson(), terms.signedContentHash(), null, null, null, null, null,
                openOfferDeadline(contract), null);
    }

    /** D139: only while the offer can still expire. */
    private static java.time.Instant openOfferDeadline(Contract contract) {
        return contract.getStatus() == ContractStatus.OFFERED || contract.getStatus() == ContractStatus.NEGOTIATING
                ? contract.getOfferExpiresAt() : null;
    }
}
