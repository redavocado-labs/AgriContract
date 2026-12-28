package com.agricontract.inspection.application.readmodel;

import com.agricontract.inspection.application.dto.InspectionGoods;

import java.time.Instant;

public record InspectorAssignment(String commissionId, String contractId, String milestoneId,
                                  Instant assignedAt, Instant reportDueAt, Instant endedAt,
                                  Status status, boolean declineAllowed,
                                  InspectionGoods goods) {
    public enum Status { PENDING, SUBMITTED, CANCELLED, EXPIRED }
}
