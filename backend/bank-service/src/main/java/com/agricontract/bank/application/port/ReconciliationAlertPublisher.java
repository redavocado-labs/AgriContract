package com.agricontract.bank.application.port;

import com.agricontract.bank.application.dto.AuditedMilestone;
import com.agricontract.bank.domain.model.EntryType;

import java.math.BigDecimal;
import java.util.Map;

public interface ReconciliationAlertPublisher {
    void mismatch(String contractId, AuditedMilestone auditRecord, Map<EntryType, BigDecimal> ledgerAmounts);
}
