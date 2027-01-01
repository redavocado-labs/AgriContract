package com.agricontract.contract.infrastructure.web.dto;

import com.agricontract.contract.application.dto.MilestoneDetailView;
import com.agricontract.contract.application.dto.MilestoneGuideViews;
import com.agricontract.contract.application.dto.MilestoneSummary;
import com.agricontract.contract.domain.model.inspection.InspectionReport;
import com.agricontract.contract.domain.model.milestone.Milestone;
import com.agricontract.contract.domain.model.milestone.MilestoneEvidenceFile;
import com.agricontract.contract.domain.model.milestone.SellerWeighDeclaration;
import com.agricontract.contract.domain.model.milestone.SellerWeight;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.math.BigDecimal;
import java.util.List;

/**
 * MilestoneDetailResponse (golden-flow-api.yaml, D84). Every key is always present; a block is null until its step
 * has happened. settlement is null until the milestone is SETTLED; flag is null until the milestone is flagged (MilestoneFlagView); breachCaseId is the milestone's latest breach case,
 * whoever opened it (D125), null when none.
 */
@JsonInclude(JsonInclude.Include.ALWAYS)
public record MilestoneDetailResponse(String contractId, MilestoneResponse milestone,
                                      SellerDeclarationView sellerDeclaration, BuyerReceiptView buyerReceipt, FlagView flag,
                                      List<EvidenceView> evidence, SettlementView settlement, String breachCaseId,
                                      DisputeExitView disputeExit, RemedyDecisionResponse remedyDecision,
                                      ForceMajeureClaimResponse forceMajeure, int forceMajeureClaimsLeft,
                                      InspectionView inspection, MeasuredView measured,
                                      List<String> availableActions, NextStepView nextStep,
                                      List<OutcomeView> outcomePreview) {

    /** MilestoneResponse, shared with the contract detail (D99). */
    public static MilestoneResponse summary(MilestoneSummary s) {
        Milestone m = s.milestone();
        return new MilestoneResponse(m.milestoneId(), m.milestoneIndex(), m.status().name(),
                m.fundingStatus().name(), m.fundingScheduledDate().toString(), kg(m.committedQuantity()),
                m.batchAmount() == null ? null : m.batchAmount().wire(), s.effectiveUnitPrice().wire(), null,
                m.expectedDeliveryDate().toString(), m.graceDays(), m.fundingDelayBusinessDays(),
                s.effectiveDeliveryDeadline().toString(), m.lastFundingFailureReason(),
                FundingCureView.from(s.fundingCure()));
    }

    public static MilestoneDetailResponse from(MilestoneDetailView view) {
        Milestone m = view.milestone();
        MilestoneResponse summary = summary(new MilestoneSummary(m, view.effectiveUnitPrice(),
                view.effectiveDeliveryDeadline(), view.fundingCure()));
        SellerDeclarationView declaration = null;
        if (view.sellerDeclaration() != null) {
            SellerWeighDeclaration d = view.sellerDeclaration().declaration();
            declaration = new SellerDeclarationView(d.declarationNumber(), kg(d.declaredWeight()), d.evidenceFileId(),
                    d.deliveryCertificateFileId(), d.declaredAt().toString(),
                    view.sellerDeclaration().correctionWindowClosesAt().toString(),
                    view.sellerDeclaration().buyerReceiveWindowClosesAt().toString());
        }
        BuyerReceiptView receipt = null;
        if (view.buyerReceipt() != null) {
            var r = view.buyerReceipt().receipt();
            receipt = new BuyerReceiptView(kg(r.receivedWeight()), r.evidenceFileId(), r.certificateFileId(),
                    r.receivedAt().toString(), view.buyerReceipt().confirmWindowClosesAt().toString());
        }
        List<EvidenceView> evidence = view.evidence().stream().map(MilestoneDetailResponse::evidence).toList();
        SettlementView settlement = null;
        if (m.settlement() != null) {
            var s = m.settlement();
            settlement = new SettlementView(s.path().name(), kg4(s.billableQuantityKg()), s.sellerAmount().wire(),
                    s.buyerRefundAmount().wire(), s.settledAt().toString());
        }
        FlagView flag = null;
        if (view.flag() != null) {
            var f = view.flag().flag();
            flag = new FlagView(f.issueType().name(), f.flaggedAt().toString(),
                    view.flag().sellerResponseWindowClosesAt().toString(),
                    f.contestedAt() == null ? null : f.contestedAt().toString(),
                    f.contestedBy() == null ? null : f.contestedBy().name(), f.note(), f.responseNote());
        }
        DisputeExitView exit = null;
        if (view.disputeExit() != null) {
            var x = view.disputeExit();
            var p = x.openProposal();
            exit = new DisputeExitView(x.buyerPosition().wire(), x.buyerPositionRefund().wire(),
                    x.sellerPosition().wire(), x.sellerPositionRefund().wire(), x.concedeAllowed(),
                    x.settlementAllowed(), p == null ? null : new SettlementProposalView(
                            p.agreedSellerEntitlementAmount().wire(), x.openProposalRefund().wire(),
                            p.proposedByRole().name(), p.proposedAt().toString()));
        }
        return new MilestoneDetailResponse(view.contractId(), summary, declaration, receipt, flag, evidence,
                settlement, view.breachCaseId(), exit,
                view.remedyDecision() == null ? null : RemedyDecisionResponse.from(view.remedyDecision()),
                view.forceMajeure() == null ? null : ForceMajeureClaimResponse.from(view.forceMajeure()),
                view.forceMajeureClaimsLeft(), InspectionView.from(view.guide().inspection()),
                MeasuredView.from(view.guide().measured()),
                view.guide().availableActions().stream().map(Enum::name).toList(),
                NextStepView.from(view.guide().nextStep(), m.milestoneId()),
                view.guide().outcomePreview().stream().map(o -> new OutcomeView(o.choice().name(),
                        o.sellerAmount().wire(), o.buyerRefundAmount().wire())).toList());
    }

    /**
     * #1052. tier is always LEVEL_1_5 for now. inspectorOrgName and reportFileId stay null: inspection.level1_5_assigned
     * and inspection.report_confirmed do not carry them.
     */
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record InspectionView(String tier, String status, String inspectorOrgName, String reportDueAt,
                                 String reportFileId) {
        static InspectionView from(MilestoneGuideViews.InspectionBlock i) {
            return i == null ? null : new InspectionView(InspectionReport.LEVEL_1_5, i.status().name(), null,
                    i.reportDueAt() == null ? null : i.reportDueAt().toString(), null);
        }
    }

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record MeasuredView(BigDecimal measuredKg, BigDecimal acceptedKg, BigDecimal moisturePercent,
                               BigDecimal foreignMatterPercent, BigDecimal blackBrokenBeansPercent) {
        static MeasuredView from(MilestoneGuideViews.MeasuredBlock b) {
            return b == null ? null : new MeasuredView(plain(b.measuredKg()), plain(b.acceptedKg()),
                    plain(b.moisturePercent()), plain(b.foreignMatterPercent()), plain(b.blackBrokenBeansPercent()));
        }

        private static BigDecimal plain(BigDecimal value) {
            return new BigDecimal(value.stripTrailingZeros().toPlainString());
        }
    }

    /** NextStep of golden-flow-api.yaml. */
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record NextStepView(String waitingOn, String type, String dueAt, String milestoneId) {
        static NextStepView from(MilestoneGuideViews.NextStep s, String milestoneId) {
            return s == null ? null : new NextStepView(s.waitingOn().name(), s.type().name(),
                    s.dueAt() == null ? null : s.dueAt().toString(), milestoneId);
        }
    }

    public record OutcomeView(String action, String sellerAmount, String buyerRefundAmount) {
    }

    private static EvidenceView evidence(MilestoneEvidenceFile f) {
        return new EvidenceView(f.fileId(), f.uploaderRole().name(), f.scanStatus().name(),
                f.uploadedAt().toString(), f.fileName(), f.contentType(), f.sizeBytes());
    }

    /** A JSON number with no trailing zeros. */
    private static BigDecimal kg(BigDecimal value) {
        return new BigDecimal(SellerWeight.plain(value));
    }

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record MilestoneResponse(String milestoneId, int milestoneIndex, String status, String fundingStatus,
                                    String fundingScheduledDate, BigDecimal committedQuantity, String batchAmount,
                                    String effectiveUnitPrice, Object acceptedPriceAdjustment,
                                    String expectedDeliveryDate, int graceDays, int fundingDelayBusinessDays,
                                    String effectiveDeliveryDeadline, String fundingFailureReason,
                                    FundingCureView fundingCure) {
    }

    /** FundingCureView (#239, D117): deadline is null while PAUSED. */
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record FundingCureView(String status, String deadline) {
        public static FundingCureView from(com.agricontract.contract.domain.model.milestone.FundingCure cure) {
            if (cure == null) {
                return null;
            }
            return new FundingCureView(cure.status().name(),
                    cure.shownDeadline() == null ? null : cure.shownDeadline().toString());
        }
    }

    /** The billable quantity is exact (up to four decimals), a JSON number with no trailing zeros. */
    private static BigDecimal kg4(BigDecimal value) {
        return value.stripTrailingZeros();
    }

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record FlagView(String issueType, String flaggedAt, String sellerResponseWindowClosesAt,
                           String contestedAt, String contestedBy, String note, String responseNote) {
    }

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record SettlementView(String path, BigDecimal billableQuantityKg, String sellerAmount,
                                 String buyerRefundAmount, String settledAt) {
    }

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record SellerDeclarationView(int declarationNumber, BigDecimal sellerDeclaredWeight,
                                        String sellerEvidenceFileId, String deliveryCertificateFileId,
                                        String declaredAt, String correctionWindowClosesAt,
                                        String buyerReceiveWindowClosesAt) {
    }

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record BuyerReceiptView(BigDecimal buyerReceivedWeight, String buyerEvidenceFileId,
                                   String deliveryCertificateFileId, String receivedAt,
                                   String confirmWindowClosesAt) {
    }

    /** MilestoneDisputeExitView (D92). */
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record DisputeExitView(String buyerPositionAmount, String buyerPositionRefundAmount,
                                  String sellerPositionAmount, String sellerPositionRefundAmount,
                                  boolean concedeAllowed, boolean settlementAllowed,
                                  SettlementProposalView openProposal) {
    }

    /** MilestoneSettlementProposalView (D92). */
    public record SettlementProposalView(String agreedSellerEntitlementAmount, String agreedBuyerRefundAmount,
                                         String proposedByRole, String proposedAt) {
    }

    /** fileName, contentType and sizeBytes are left out for a file uploaded before they were kept (#1052). */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record EvidenceView(String fileId, String uploadedByRole, String status, String uploadedAt,
                               String fileName, String contentType, Long sizeBytes) {
    }
}
