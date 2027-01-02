package com.agricontract.contract.infrastructure.web.dto;

import com.agricontract.contract.application.dto.MyWorkViews;
import com.agricontract.contract.application.dto.MyWorkViews.DisputeKind;
import com.agricontract.contract.application.dto.PagedResult;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonUnwrapped;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.function.Function;

/** Bodies of the lists across a party's contracts (golden-flow-api.yaml, #1051). Every key is always present. */
public final class MyWorkResponses {
    private MyWorkResponses() {
    }

    /** MyContractTasks. */
    public record Tasks(List<Task> tasks, List<Upcoming> upcoming, MyWorkViews.Counts counts) {
        public static Tasks from(MyWorkViews.Tasks t) {
            return new Tasks(t.tasks().stream().map(Task::from).toList(),
                    t.upcoming().stream().map(Upcoming::from).toList(), t.counts());
        }
    }

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Task(String type, String contractId, String milestoneId, String productName,
                       String counterpartyOrgName, String dueAt) {
        static Task from(MyWorkViews.Task t) {
            return new Task(t.type().name(), t.contractId(), t.milestoneId(), t.productName(),
                    t.counterpartyOrgName(), text(t.dueAt()));
        }
    }

    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record Upcoming(String type, String contractId, String milestoneId, String productName,
                           String counterpartyOrgName, String date) {
        static Upcoming from(MyWorkViews.Upcoming u) {
            return new Upcoming(u.type().name(), u.contractId(), u.milestoneId(), u.productName(),
                    u.counterpartyOrgName(), u.date().toString());
        }
    }

    /** MyMilestoneRow. */
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record MilestoneRow(String contractId, String milestoneId, int milestoneIndex, String productName,
                               String counterpartyOrgName, String status, String fundingDate, String deliveryDeadline,
                               BigDecimal committedQuantityKg, String amount) {
        public static MilestoneRow from(MyWorkViews.MilestoneRow m) {
            return new MilestoneRow(m.contractId(), m.milestoneId(), m.milestoneIndex(), m.productName(),
                    m.counterpartyOrgName(), m.status().name(), m.fundingDate().toString(),
                    m.deliveryDeadline().toString(), m.quantityKg(), m.amount().wire());
        }
    }

    /** MyDisputeRow. */
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record DisputeRow(String breachCaseId, String forceMajeureClaimId, String contractId, String milestoneId,
                             String kind, String productName, String counterpartyOrgName, String reason, String status,
                             boolean againstMe, String openedAt, String dueAt, String amountAtStake) {
        public static DisputeRow from(MyWorkViews.DisputeRow d) {
            return new DisputeRow(d.kind() == DisputeKind.BREACH_CASE ? d.caseId() : null,
                    d.kind() == DisputeKind.FORCE_MAJEURE ? d.caseId() : null, d.contractId(), d.milestoneId(),
                    d.kind().name(), d.productName(), d.counterpartyOrgName(), d.reason(), d.status().name(),
                    d.againstMe(), d.openedAt().toString(), text(d.dueAt()),
                    d.amountAtStake() == null ? null : d.amountAtStake().wire());
        }
    }

    /** ContractFileRow plus its contract. */
    @JsonInclude(JsonInclude.Include.ALWAYS)
    public record FileRow(String contractId, String productName, @JsonUnwrapped ContractReadResponses.FileRow file) {
        public static FileRow from(MyWorkViews.FileRow f) {
            return new FileRow(f.file().contractId(), f.productName(), ContractReadResponses.FileRow.from(f.file()));
        }
    }

    public record Page<T>(List<T> content, int page, int size, long totalElements, int totalPages) {
        public static <S, T> Page<T> from(PagedResult<S> result, Function<S, T> row) {
            return new Page<>(result.content().stream().map(row).toList(), result.page(), result.size(),
                    result.totalElements(), result.totalPages());
        }
    }

    private static String text(Instant at) {
        return at == null ? null : at.toString();
    }
}
