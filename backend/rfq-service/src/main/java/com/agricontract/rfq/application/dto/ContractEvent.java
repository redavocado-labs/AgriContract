package com.agricontract.rfq.application.dto;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * One contract.* event as rfq-service needs it (design §5). rfqId only on contract.created; quantity null on
 * contract.terminated.
 */
public record ContractEvent(UUID eventId, String eventType, UUID contractId, UUID rfqId, BigDecimal quantityKg) {
}
