package com.agricontract.inspection.application.port;

import java.time.Instant;
import java.util.List;
import com.agricontract.inspection.application.readmodel.InspectorAssignment.Status;

public interface StaffAssignmentQuery {
    record Assignment(String commissionId, String contractId, String milestoneId, String inspectorId,
                      Instant assignedAt, Instant reportDueAt, Status status) {}
    record Page(List<Assignment> content, long totalElements) {}
    Page list(String status, int page, int size, Instant now);
}
