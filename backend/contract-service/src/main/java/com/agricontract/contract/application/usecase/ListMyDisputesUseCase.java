package com.agricontract.contract.application.usecase;

import com.agricontract.contract.application.dto.MyWorkViews.DisputeKind;
import com.agricontract.contract.application.dto.MyWorkViews.DisputeRow;
import com.agricontract.contract.application.dto.MyWorkViews.DisputeStatus;
import com.agricontract.contract.application.dto.MyWorkViews.StoredDispute;
import com.agricontract.contract.application.dto.PagedResult;
import com.agricontract.contract.application.port.MyWorkReader;
import com.agricontract.contract.application.port.TransactionRunner;
import com.agricontract.contract.application.service.MilestoneGuides;
import com.agricontract.contract.domain.model.breach.BreachCaseStatus;
import com.agricontract.contract.domain.model.breach.ContestStatus;
import com.agricontract.contract.domain.model.consent.SignerRole;
import com.agricontract.contract.domain.model.terms.VndAmount;
import com.agricontract.contract.domain.repository.PageQuery;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Instant;

/** listMyDisputes (#1051): every flag, breach case and force majeure claim of the caller's contracts, open first. */
@Service
@RequiredArgsConstructor
public class ListMyDisputesUseCase {
    private final MyWorkReader reader;
    private final MilestoneGuides guides;
    private final TransactionRunner transactions;

    public PagedResult<DisputeRow> execute(String userId, Boolean open, int pageNumber, int size) {
        PageQuery page = PageQuery.strict(pageNumber, size);
        return transactions.inTransaction(() -> {
            var found = reader.disputes(userId, open, page.page(), page.size());
            return PagedResult.of(found.content().stream().map(this::row).toList(), page, found.totalElements());
        });
    }

    private DisputeRow row(StoredDispute d) {
        DisputeStatus status = status(d);
        return new DisputeRow(d.kind(), d.caseId(), d.contractId(), d.milestoneId(), d.productName(),
                d.counterpartyOrgName(), d.reason(), status, againstMe(d), d.openedAt(), dueAt(d, status),
                d.batchAmount() == null ? null : new VndAmount(d.batchAmount()));
    }

    static DisputeStatus status(StoredDispute d) {
        if (!d.open()) {
            return DisputeStatus.RESOLVED;
        }
        if (d.kind() == DisputeKind.FLAG) {
            return DisputeStatus.AWAITING_RESPONSE;
        }
        if (d.contestStatus() == ContestStatus.CONTESTED) {
            return DisputeStatus.CONTESTED;
        }
        if (d.contestStatus() == ContestStatus.OPEN) {
            // D127: the window does not run while a force majeure claim holds the decision.
            return d.held() ? DisputeStatus.DECISION : DisputeStatus.CONTEST_WINDOW;
        }
        boolean toInspect = d.kind() == DisputeKind.BREACH_CASE && d.inspectionOpen() && !d.computed()
                && !d.decidedOnRecord();
        return toInspect ? DisputeStatus.INSPECTION : DisputeStatus.DECISION;
    }

    /** D189: the party reported until a decision, then the party it finds at fault; nobody for a no-fault one. */
    static boolean againstMe(StoredDispute d) {
        boolean decided = d.caseStatus() == BreachCaseStatus.RESOLVED;
        SignerRole against = decided ? d.finalRole() : d.allegedRole();
        return against == d.viewer();
    }

    private Instant dueAt(StoredDispute d, DisputeStatus status) {
        return switch (status) {
            case AWAITING_RESPONSE -> guides.responseWindowClosesAt(d.openedAt());
            case CONTEST_WINDOW -> d.contestDeadline();
            case INSPECTION -> d.reportDueAt();
            case CONTESTED -> d.secondReportPending() ? d.reportDueAt() : null;
            case DECISION, RESOLVED -> null;
        };
    }
}
