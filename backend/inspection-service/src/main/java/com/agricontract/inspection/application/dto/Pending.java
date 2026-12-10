package com.agricontract.inspection.application.dto;

public record Pending(String reportId, String fileId, String reportFileHash, String receivedAt, String senderDomain,
                   String spfDkimResult, String subject, String commissionId, String contractId, String milestoneId) {}
