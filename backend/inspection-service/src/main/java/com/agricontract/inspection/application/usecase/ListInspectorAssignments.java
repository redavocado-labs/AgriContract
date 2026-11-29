package com.agricontract.inspection.application.usecase;

import com.agricontract.inspection.application.port.AuthenticatedInspectorPort;
import com.agricontract.inspection.application.port.InspectorAssignmentQuery;
import com.agricontract.inspection.application.port.TransactionRunner;
import com.agricontract.inspection.application.readmodel.InspectorAssignment;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class ListInspectorAssignments {
    private final AuthenticatedInspectorPort identity;
    private final InspectorAssignmentQuery assignments;
    private final TransactionRunner transactions;

    public ListInspectorAssignments(AuthenticatedInspectorPort identity, InspectorAssignmentQuery assignments,
                                    TransactionRunner transactions) {
        this.identity = identity;
        this.assignments = assignments;
        this.transactions = transactions;
    }

    public List<InspectorAssignment> list() {
        return transactions.inReadOnlyTransaction(
                () -> assignments.findForInspector(identity.requireInspectorId()));
    }
}
