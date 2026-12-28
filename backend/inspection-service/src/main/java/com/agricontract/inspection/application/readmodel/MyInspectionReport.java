package com.agricontract.inspection.application.readmodel;

import java.time.Instant;
import java.util.Map;

public record MyInspectionReport(String commissionId, String reportFileId, Instant submittedAt,
                                 Map<String, Object> normalizedResult) {}
