package com.agricontract.contract.application.dto;

import com.agricontract.contract.domain.model.breach.BreachCaseStatus;
import com.agricontract.contract.domain.model.breach.BreachReasonCode;
import com.agricontract.contract.domain.model.breach.BreachRequester;
import com.agricontract.contract.domain.model.breach.ContestStatus;
import com.agricontract.contract.domain.model.consent.SignerRole;
import com.agricontract.contract.domain.model.milestone.MilestoneEvidenceFile;
import com.agricontract.contract.domain.model.milestone.MilestoneStatus;
import com.agricontract.contract.domain.model.terms.VndAmount;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/** What a BUYER or SELLER sees across all their contracts (#1051). */
public final class MyWorkViews {
    private MyWorkViews() {
    }

    public enum TaskType {
        SIGN, CONFIRM_REPLACEMENT, CONFIRM_TERMINATION, WEIGH, RECEIVE, CONFIRM_OR_FLAG, RESPOND_TO_FLAG, CURE_FUNDING,
        CONTEST
    }

    /** milestoneId is null for a task on the contract itself, dueAt when nothing ends the wait. */
    public record Task(TaskType type, String contractId, String milestoneId, String productName,
                       String counterpartyOrgName, Instant dueAt) {
    }

    public enum UpcomingType {
        FUNDING, DELIVERY
    }

    public record Upcoming(UpcomingType type, String contractId, String milestoneId, String productName,
                           String counterpartyOrgName, LocalDate date) {
    }

    public record Counts(long active, long awaitingSignature, long inDispute, long completed) {
    }

    public record Tasks(List<Task> tasks, List<Upcoming> upcoming, Counts counts) {
    }

    /** One milestone as stored, before its deadline is moved by the business days in {@code delayDays}. */
    public record StoredMilestone(String contractId, String milestoneId, int milestoneIndex, String productName,
                                  String counterpartyOrgName, MilestoneStatus status, LocalDate fundingDate,
                                  LocalDate expectedDeliveryDate, int delayDays, BigDecimal quantityKg,
                                  BigDecimal batchAmount, BigDecimal unitPrice) {
    }

    public record MilestoneRow(String contractId, String milestoneId, int milestoneIndex, String productName,
                               String counterpartyOrgName, MilestoneStatus status, LocalDate fundingDate,
                               LocalDate deliveryDeadline, BigDecimal quantityKg, VndAmount amount) {
    }

    public enum DisputeKind {
        FLAG, BREACH_CASE, FORCE_MAJEURE
    }

    public enum DisputeStatus {
        AWAITING_RESPONSE, INSPECTION, DECISION, CONTEST_WINDOW, CONTESTED, RESOLVED
    }

    /**
     * One flag without a case, or one case, as stored. The case fields are null for a flag.
     *
     * @param open                the dispute still waits for somebody
     * @param held                D127: a force majeure claim under review holds the decision of this case
     * @param secondReportPending D85: contested, and the first decision is neither replaced nor final yet
     * @param inspectionOpen      a Level 1.5 request of the milestone is open
     * @param reportDueAt         of the inspector assigned to that request, null without one
     */
    public record StoredDispute(DisputeKind kind, String caseId, String contractId, String milestoneId,
                                String productName, String counterpartyOrgName, SignerRole viewer, String reason,
                                Instant openedAt, boolean open, SignerRole allegedRole, SignerRole finalRole,
                                BreachRequester requestedBy, BreachCaseStatus caseStatus, ContestStatus contestStatus,
                                Instant contestDeadline, boolean computed, boolean held, boolean secondReportPending,
                                boolean inspectionOpen, Instant reportDueAt, BigDecimal batchAmount) {
        /** The reasons decided on the record never wait for an inspection (BreachCase#decidedOnRecord). */
        public boolean decidedOnRecord() {
            BreachReasonCode code = BreachReasonCode.valueOf(reason);
            return code.decidedWithoutInspection()
                    || (code == BreachReasonCode.SHORTFALL && requestedBy == BreachRequester.SYSTEM);
        }
    }

    /** againstMe (D189): before a decision the party reported, after it the party found at fault. Display only. */
    public record DisputeRow(DisputeKind kind, String caseId, String contractId, String milestoneId,
                             String productName, String counterpartyOrgName, String reason, DisputeStatus status,
                             boolean againstMe, Instant openedAt, Instant dueAt, VndAmount amountAtStake) {
    }

    public record FileRow(MilestoneEvidenceFile file, String productName) {
    }

    public record Page<T>(List<T> content, long totalElements) {
    }
}
