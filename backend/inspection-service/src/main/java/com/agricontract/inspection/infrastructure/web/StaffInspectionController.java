package com.agricontract.inspection.infrastructure.web;

import com.agricontract.inspection.application.readmodel.StaffInspectionPage;
import com.agricontract.inspection.application.usecase.ListStaffInspectionAssignments;
import org.springframework.web.bind.annotation.*;

@RestController
public class StaffInspectionController {
    private final ListStaffInspectionAssignments assignments;
    public StaffInspectionController(ListStaffInspectionAssignments assignments) { this.assignments = assignments; }

    @GetMapping("/api/v1/admin/inspections/assignments")
    public StaffInspectionPage listInspectionAssignmentsForStaff(@RequestParam(required = false) String status,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return assignments.list(status, page, size);
    }
}
