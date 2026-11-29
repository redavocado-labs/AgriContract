package com.agricontract.inspection.application.readmodel;

import java.time.Instant;

public record InspectorAssignment(String commissionId, String contractId, String milestoneId,
                                  Instant assignedAt, Instant reportDueAt, Instant endedAt,
                                  ReportStatus reportStatus) {
    public enum ReportStatus { PENDING, SUBMITTED }
}
