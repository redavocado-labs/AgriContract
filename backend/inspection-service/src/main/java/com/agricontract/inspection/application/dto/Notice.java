package com.agricontract.inspection.application.dto;

public record Notice(String emailNoticeId, String senderDomain, String spfDkimResult, String subject, String snippet,
                  String receivedAt, String suggestedCommissionId, String suggestedCaseId, boolean handled) {}
