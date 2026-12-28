package com.agricontract.inspection.application.readmodel;

import java.time.Instant;
import java.util.List;

public record StaffInspectionPage(List<Row> content, int page, int size, long totalElements, long totalPages) {
    public record Row(String commissionId, String contractId, String milestoneId, String inspectorId,
                      String inspectorOrgName, Instant assignedAt, Instant reportDueAt, InspectorAssignment.Status status) {}
}
