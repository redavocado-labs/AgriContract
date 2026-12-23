package com.agricontract.contract.domain.repository;

import com.agricontract.contract.domain.model.vo.ContractStatus;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

/** One contract as a table row, read without loading its aggregate. */
public record ContractSummary(String contractId, Instant createdAt, ContractStatus status, String buyerId,
                              String productName, String buyerOrgName, String sellerOrgName, BigDecimal quantity,
                              String quantityUnit, BigDecimal agreedPrice, String currency,
                              LocalDate deliveryDeadline) {
}
