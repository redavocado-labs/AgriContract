package com.agricontract.inspection.application.port;

import com.agricontract.inspection.application.readmodel.MyInspectionReport;
import java.util.Optional;

public interface InspectorReportQuery {
    /** An existing assignment may not yet have a submitted report. */
    record AssignmentReport(String inspectorId, MyInspectionReport report) {}
    Optional<AssignmentReport> find(String commissionId, String inspectorId);
}
