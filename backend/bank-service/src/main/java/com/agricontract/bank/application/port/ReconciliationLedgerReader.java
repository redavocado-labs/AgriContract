package com.agricontract.bank.application.port;

import com.agricontract.bank.domain.model.EntryType;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;

public interface ReconciliationLedgerReader {
    List<String> findActiveContracts(Instant from, Instant to);

    Map<EntryType, BigDecimal> sumMilestonePayments(String contractId, String milestoneId);

    BigDecimal sumPenalty(String contractId, String milestoneId, String remedyDecisionId);
}
