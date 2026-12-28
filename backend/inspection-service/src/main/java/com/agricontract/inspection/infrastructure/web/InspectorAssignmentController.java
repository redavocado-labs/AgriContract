package com.agricontract.inspection.infrastructure.web;

import com.agricontract.inspection.application.dto.InspectionGoods;
import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;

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
    public List<AssignmentResponse> listMyInspectionAssignments() {
        return assignments.list().stream().map(AssignmentResponse::from).toList();
    }
    public record AssignmentResponse(String commissionId, String contractId, String milestoneId,
            Instant assignedAt, Instant reportDueAt, Instant endedAt,
            InspectorAssignment.Status status, boolean declineAllowed,
            @JsonInclude(JsonInclude.Include.NON_NULL)
            InspectionGoods goods) {
        static AssignmentResponse from(InspectorAssignment row) {
            return new AssignmentResponse(row.commissionId(), row.contractId(), row.milestoneId(), row.assignedAt(),
                    row.reportDueAt(), row.endedAt(), row.status(), row.declineAllowed(), row.goods());
        }
    }
}
