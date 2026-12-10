package com.agricontract.inspection.application.port;

import java.time.Instant;

public interface ReportFileBindings {
    void bind(String fileId, String commissionId, Instant uploadedAt);
    boolean belongsTo(String fileId, String commissionId);
}
