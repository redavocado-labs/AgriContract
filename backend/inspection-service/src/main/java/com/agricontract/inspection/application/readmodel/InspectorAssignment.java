package com.agricontract.inspection.application.readmodel;

import java.time.Instant;

public record InspectorAssignment(String commissionId, String contractId, String milestoneId,
                                  Instant assignedAt, Instant reportDueAt, Instant endedAt,
                                  Status status) {
    public enum Status { PENDING, SUBMITTED, CANCELLED, EXPIRED }
}
