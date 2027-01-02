package com.agricontract.contract.infrastructure.web.dto;

import com.agricontract.contract.application.dto.ReplacementView;
import com.agricontract.contract.application.dto.ActivationRecoveryView;
import com.agricontract.contract.application.dto.CoffeeContractView;
import com.agricontract.contract.application.dto.ContractOverview;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonRawValue;
import com.fasterxml.jackson.annotation.JsonUnwrapped;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import com.agricontract.contract.application.dto.TerminationView;
import com.agricontract.contract.domain.model.consent.SignerRole;
import com.agricontract.contract.domain.model.termination.TerminationRights.Right;

/**
 * ContractResponse of golden-flow-api.yaml, without the Phase 1 response wrapper (D32). terms is written as the
 * stored canonical JSON so the client sees exactly the bytes behind signedContentHash. Milestones in order (D99).
 */
public record CoffeeContractResponse(
        String contractId,
        String listingId,
        BigDecimal reservedQuantity,
        String buyerId,
        String sellerId,
        String status,
        @JsonRawValue String terms,
        String signedContentHash,
        List<MilestoneDetailResponse.MilestoneResponse> milestones,
        @JsonInclude(JsonInclude.Include.NON_NULL) ActivationRecovery activationRecovery,
        @JsonInclude(JsonInclude.Include.NON_NULL) TerminalDecision terminalDecision,
        @JsonInclude(JsonInclude.Include.NON_NULL) Proposal mutualTerminationProposal,
        @JsonInclude(JsonInclude.Include.NON_NULL) Map<SignerRole, Long> mutualTerminationProposalsUsed,
        @JsonInclude(JsonInclude.Include.NON_NULL) List<TerminationRight> terminationRights,
        String replacesContractId,
        String supersededByContractId,
        @JsonInclude(JsonInclude.Include.NON_NULL) ReplacementProposal replacementProposal,
        @JsonInclude(JsonInclude.Include.NON_NULL) Map<SignerRole, Long> replacementProposalsUsed,
        String offerExpiresAt,
        @JsonUnwrapped Overview overview) {

    /**
     * #1051. A key is left out, not null, when there is nothing to say: no next step, a contract still running, or the
     * answer of a command (create, revise), which does not compute them.
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Overview(String productName, String buyerOrgName, String sellerOrgName, String createdAt,
                           String updatedAt, Amounts amounts, List<ContractOverview.Action> availableActions,
                           NextStep nextStep, List<SignedBy> signedBy, String endReason, String endedAt,
                           Boolean listingAvailable) {
        static Overview from(ContractOverview o) {
            return o == null ? null : new Overview(o.productName(), o.buyerOrgName(), o.sellerOrgName(),
                    text(o.createdAt()), text(o.updatedAt()), new Amounts(o.total().wire(), o.buyerDeposit().wire(),
                    o.sellerDeposit().wire()), o.availableActions(), NextStep.from(o.nextStep()),
                    o.signedBy().stream().map(s -> new SignedBy(s.role(), s.signedAt().toString())).toList(),
                    text(o.endReason()), text(o.endedAt()), o.listingAvailable());
        }

        private static String text(Object value) {
            return value == null ? null : value.toString();
        }
    }

    public record Amounts(String total, String buyerDeposit, String sellerDeposit) {
    }

    public record SignedBy(SignerRole role, String signedAt) {
    }

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record NextStep(String waitingOn, String type, String dueAt, String milestoneId) {
        static NextStep from(ContractOverview.NextStep s) {
            return s == null ? null : new NextStep(s.waitingOn().name(), s.type().name(),
                    s.dueAt() == null ? null : s.dueAt().toString(), s.milestoneId());
        }
    }

    /** D128: the open replacement draft; confirmedAt null until the other party confirms. */
    public record ReplacementProposal(String replacementContractId, SignerRole proposedBy, String proposedAt,
                                      String expiresAt, @JsonInclude(JsonInclude.Include.ALWAYS) String confirmedAt) {
        static ReplacementProposal from(ReplacementView.Proposal p) {
            return p == null ? null : new ReplacementProposal(p.replacementContractId(), p.proposedBy(),
                    p.proposedAt().toString(), p.expiresAt().toString(),
                    p.confirmedAt() == null ? null : p.confirmedAt().toString());
        }
    }

    public record Proposal(SignerRole proposedBy, String proposedAt, String expiresAt) {
        static Proposal from(TerminationView.Proposal p) {
            return p == null ? null : new Proposal(p.proposedBy(), p.proposedAt().toString(), p.expiresAt().toString());
        }
    }

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record TerminationRight(String attributionDecisionId, String breachCaseId, SignerRole holderRole,
                                   String breachReasonCode, String expiresAt, boolean blocked) {
        static TerminationRight from(Right right) {
            return new TerminationRight(right.attributionDecisionId(), right.breachCaseId(), right.holderRole(),
                    right.breachReasonCode().name(), right.expiresAt() == null ? null : right.expiresAt().toString(),
                    right.blocked());
        }
    }

    /** D99: present from the final money decision on; moneyCleared once the contract reached targetStatus. */
    public record TerminalDecision(String targetStatus, boolean moneyCleared, RemedyDecisionResponse remedyDecision) {
    }

    /** Present only after escrow.deposit_lock_failed (golden-flow-api ContractResponse.activationRecovery, D42). */
    public record ActivationRecovery(String depositLockFailedAt, String oneSidedCancelAllowedFrom,
                                     List<String> cancelRequestedBy) {
    }

    public static CoffeeContractResponse from(CoffeeContractView view) {
        ActivationRecoveryView recovery = view.activationRecovery();
        return new CoffeeContractResponse(view.contractId(), view.listingId(), view.reservedQuantity(),
                view.buyerId(), view.sellerId(), view.status().name(), view.termsJson(), view.signedContentHash(),
                view.milestones().stream().map(MilestoneDetailResponse::summary).toList(),
                recovery == null ? null : new ActivationRecovery(
                        recovery.depositLockFailedAt().toString(), recovery.oneSidedCancelAllowedFrom().toString(),
                        recovery.cancelRequestedBy()),
                view.terminalDecision() == null ? null : new TerminalDecision(
                        view.terminalDecision().targetStatus().name(), view.terminalDecision().moneyCleared(),
                        RemedyDecisionResponse.from(view.terminalDecision().remedyDecision())),
                view.termination() == null ? null : Proposal.from(view.termination().proposal()),
                view.termination() == null ? null : view.termination().proposalsUsed(),
                view.termination() == null ? null : view.termination().rights().stream().map(TerminationRight::from).toList(),
                view.replacement() == null ? null : view.replacement().replacesContractId(),
                view.replacement() == null ? null : view.replacement().supersededByContractId(),
                view.replacement() == null ? null : ReplacementProposal.from(view.replacement().proposal()),
                view.replacement() == null ? null : view.replacement().proposalsUsed(),
                view.offerExpiresAt() == null ? null : view.offerExpiresAt().toString(),
                Overview.from(view.overview()));
    }
}
