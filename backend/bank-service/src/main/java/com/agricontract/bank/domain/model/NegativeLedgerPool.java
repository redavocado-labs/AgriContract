package com.agricontract.bank.domain.model;

import java.math.BigDecimal;

public record NegativeLedgerPool(String contractId, FundType fundType, String milestoneId, BigDecimal balance) {
}
