package com.agricontract.bank.application.dto;

import com.agricontract.bank.domain.model.EntryType;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

public record AuditedMilestone(String recordId, UUID sourceEventId, UUID correlationId, String milestoneId,
                               String remedyDecisionId, Map<EntryType, BigDecimal> expectedAmounts) {
}
