package com.agricontract.product.application.dto;

import com.agricontract.product.domain.model.vo.TerminationType;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * @param undeliveredQuantity null when nothing was left undelivered, or when the event was published before #1154
 */
public record ContractTerminatedCommand(
        UUID eventId,
        String contractId,
        TerminationType terminationType,
        BigDecimal undeliveredQuantity
) {}
