package com.agricontract.inspection.application.usecase;

import com.agricontract.inspection.application.port.InspectorAssignmentQuery;
import com.agricontract.inspection.application.port.TransactionRunner;
import com.agricontract.inspection.application.readmodel.InspectorAssignment;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class ListInspectorAssignments {
    private final InspectorEligibilityGate eligibility;
    private final InspectorAssignmentQuery assignments;
    private final TransactionRunner transactions;

    public ListInspectorAssignments(InspectorEligibilityGate eligibility, InspectorAssignmentQuery assignments,
                                    TransactionRunner transactions) {
        this.eligibility = eligibility;
        this.assignments = assignments;
        this.transactions = transactions;
    }

    public List<InspectorAssignment> list() {
        return transactions.inReadOnlyTransaction(
                () -> assignments.findForInspector(eligibility.requireEligibleInspector()));
    }
}
