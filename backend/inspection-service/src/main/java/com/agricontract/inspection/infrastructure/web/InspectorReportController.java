package com.agricontract.inspection.infrastructure.web;

import com.agricontract.inspection.application.readmodel.MyInspectionReport;
import com.agricontract.inspection.application.usecase.ReadMyInspectionReport;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class InspectorReportController {
    private final ReadMyInspectionReport reports;

    public InspectorReportController(ReadMyInspectionReport reports) { this.reports = reports; }

    @GetMapping("/api/v1/inspector/assignments/{commissionId}/report")
    public MyInspectionReport getMyInspectionReport(@PathVariable String commissionId) {
        return reports.read(commissionId);
    }
}
