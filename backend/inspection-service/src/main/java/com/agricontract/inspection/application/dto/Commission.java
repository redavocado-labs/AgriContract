package com.agricontract.inspection.application.dto;

public record Commission(String commissionId, String contractId, String milestoneId, String org, String status,
                      String requestedAt, String reportDueAt, String caseId, String requestEmail) {}
