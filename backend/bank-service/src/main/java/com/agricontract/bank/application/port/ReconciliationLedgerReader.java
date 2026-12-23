package com.agricontract.bank.application.port;

import com.agricontract.bank.domain.model.EntryType;

import java.math.BigDecimal;
import java.util.Map;

public interface ReconciliationLedgerReader {
    Map<EntryType, BigDecimal> sumMilestonePayments(String contractId, String milestoneId);

    BigDecimal sumPenalty(String contractId, String milestoneId, String remedyDecisionId);
}
