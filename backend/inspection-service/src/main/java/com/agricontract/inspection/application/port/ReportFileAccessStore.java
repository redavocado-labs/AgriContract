package com.agricontract.inspection.application.port;

import java.time.Instant;
import java.util.Optional;

public interface ReportFileAccessStore {
    record BoundReport(String reportId, String fileId, String tier, String status, String inspectorId,
                       String buyerOrganizationId, String sellerOrganizationId) {}
    Optional<BoundReport> find(String contractId, String milestoneId, String fileId);
    Optional<BoundReport> findLevel2(String reportId);
    void recordRead(BoundReport report, String contractId, String milestoneId, String actorId, String role, Instant at);
}
