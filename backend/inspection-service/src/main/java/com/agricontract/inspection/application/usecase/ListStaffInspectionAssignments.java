package com.agricontract.inspection.application.usecase;

import com.agricontract.inspection.application.port.*;
import com.agricontract.inspection.application.readmodel.InspectorAssignment.Status;
import com.agricontract.inspection.application.readmodel.StaffInspectionPage;
import com.agricontract.inspection.application.exception.Level2OperationException;
import com.agricontract.inspection.application.exception.EligibilityUnavailableException;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import org.springframework.stereotype.Service;
import static com.agricontract.inspection.application.exception.Level2OperationException.Code.VALIDATION_ERROR;

@Service
public class ListStaffInspectionAssignments {
    private final Level2Identity identity;
    private final StaffAssignmentQuery assignments;
    private final InspectorEligibilityPort inspectors;
    private final TransactionRunner transactions;
    private final Clock clock;

    public ListStaffInspectionAssignments(Level2Identity identity, StaffAssignmentQuery assignments,
            InspectorEligibilityPort inspectors, TransactionRunner transactions, Clock clock) {
        this.identity = identity; this.assignments = assignments; this.inspectors = inspectors;
        this.transactions = transactions; this.clock = clock;
    }

    public StaffInspectionPage list(String status, int page, int size) {
        Level2Access.require(identity, "OPERATOR");
        if (page < 0 || page > 10000 || size < 1 || size > 100) throw new Level2OperationException(VALIDATION_ERROR);
        if (status != null) {
            try { Status.valueOf(status); }
            catch (IllegalArgumentException failure) { throw new Level2OperationException(VALIDATION_ERROR); }
        }
        var found = transactions.inReadOnlyTransaction(() -> assignments.list(status, page, size, clock.instant()));
        // Remote profile reads stay outside the database transaction. Cache only within this request.
        Map<String, String> names = new HashMap<>();
        var rows = new ArrayList<StaffInspectionPage.Row>(found.content().size());
        boolean unavailable = false;
        for (var a : found.content()) {
            if (!unavailable && !names.containsKey(a.inspectorId())) {
                try {
                    names.put(a.inspectorId(), inspectors.loadInspectorOrganizationName(a.inspectorId()));
                } catch (EligibilityUnavailableException failure) {
                    unavailable = true;
                }
            }
            rows.add(new StaffInspectionPage.Row(a.commissionId(), a.contractId(), a.milestoneId(), a.inspectorId(),
                    names.get(a.inspectorId()), a.assignedAt(), a.reportDueAt(), a.status()));
        }
        return new StaffInspectionPage(rows, page, size, found.totalElements(), (found.totalElements() + size - 1) / size);
    }
}
