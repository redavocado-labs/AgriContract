package com.agricontract.inspection.infrastructure.web;

import com.agricontract.inspection.application.readmodel.InspectorAssignment;
import com.agricontract.inspection.application.usecase.ListInspectorAssignments;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class InspectorAssignmentController {
    private final ListInspectorAssignments assignments;

    public InspectorAssignmentController(ListInspectorAssignments assignments) {
        this.assignments = assignments;
    }

    @GetMapping("/api/v1/inspector/assignments")
    public List<InspectorAssignment> listMyInspectionAssignments() {
        return assignments.list();
    }
}
