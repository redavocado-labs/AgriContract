package com.agricontract.escrow.application.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record StatementLedgerEntry(UUID entryId, Instant createdAt, UUID contractId, UUID milestoneId, UUID userId,
                                   String entryType, String fundType, BigDecimal amount, UUID remedyDecisionId) {
}
