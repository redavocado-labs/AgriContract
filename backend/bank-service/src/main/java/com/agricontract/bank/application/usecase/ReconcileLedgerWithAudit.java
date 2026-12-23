package com.agricontract.bank.application.usecase;

import com.agricontract.bank.application.dto.AuditedMilestone;
import com.agricontract.bank.application.port.AuditMilestoneReader;
import com.agricontract.bank.application.port.ReconciliationAlertPublisher;
import com.agricontract.bank.application.port.ReconciliationLedgerReader;
import com.agricontract.bank.domain.model.EntryType;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Compares every settled milestone in audit with the money the ledger moved for it (bank design §5b.1). The contracts
 * come from audit, not from the ledger: entries that are gone (a restore from an older backup) count as 0.00 and are
 * reported, instead of the contract never being looked at.
 */
public class ReconcileLedgerWithAudit {
    private static final BigDecimal ZERO = new BigDecimal("0.00");

    private final ReconciliationLedgerReader ledger;
    private final AuditMilestoneReader audit;
    private final ReconciliationAlertPublisher alerts;

    public ReconcileLedgerWithAudit(ReconciliationLedgerReader ledger, AuditMilestoneReader audit,
                                    ReconciliationAlertPublisher alerts) {
        this.ledger = ledger;
        this.audit = audit;
        this.alerts = alerts;
    }

    public void execute(Instant from, Instant to) {
        List<Mismatch> mismatches = new ArrayList<>();
        for (String contractId : audit.findContracts(from, to)) {
            for (AuditedMilestone record : audit.findMilestones(contractId, from, to)) {
                Map<EntryType, BigDecimal> amounts = ledgerAmounts(contractId, record);
                boolean mismatched = record.expectedAmounts().entrySet().stream().anyMatch(leg ->
                        leg.getValue().compareTo(amounts.getOrDefault(leg.getKey(), ZERO)) != 0);
                if (mismatched) {
                    mismatches.add(new Mismatch(contractId, record, amounts));
                }
            }
        }
        // Only issue mismatch alerts after every audit read in this run succeeds.
        mismatches.forEach(mismatch -> alerts.mismatch(mismatch.contractId(), mismatch.record(), mismatch.amounts()));
    }

    private Map<EntryType, BigDecimal> ledgerAmounts(String contractId, AuditedMilestone record) {
        if (record.remedyDecisionId() == null) {
            return ledger.sumMilestonePayments(contractId, record.milestoneId());
        }
        return Map.of(EntryType.CONTRACTUAL_PENALTY,
                ledger.sumPenalty(contractId, record.milestoneId(), record.remedyDecisionId()));
    }

    private record Mismatch(String contractId, AuditedMilestone record, Map<EntryType, BigDecimal> amounts) {
    }
}
