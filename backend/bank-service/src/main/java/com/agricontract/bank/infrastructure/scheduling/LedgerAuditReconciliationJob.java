package com.agricontract.bank.infrastructure.scheduling;

import com.agricontract.bank.application.exception.AuditUnavailableException;
import com.agricontract.bank.application.usecase.ReconcileLedgerWithAudit;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

@Slf4j
public class LedgerAuditReconciliationJob {
    private final ReconcileLedgerWithAudit reconciliation;
    private final Clock clock;
    private final Duration window;
    private final Duration settleDelay;

    public LedgerAuditReconciliationJob(ReconcileLedgerWithAudit reconciliation, Clock clock, Duration window,
                                       Duration settleDelay) {
        this.reconciliation = reconciliation;
        this.clock = clock;
        if (window.isNegative() || window.isZero()) {
            throw new IllegalArgumentException("bank.reconciliation.window must be positive");
        }
        if (settleDelay.isNegative()) {
            throw new IllegalArgumentException("bank.reconciliation.settle-delay must not be negative");
        }
        this.window = window;
        this.settleDelay = settleDelay;
    }

    @Scheduled(cron = "${bank.reconciliation.cron}", zone = "UTC", scheduler = "ledgerAuditScheduler")
    public void run() {
        try {
            // Audit records a settlement before the bank books its release. A milestone settled just now would be a false
            // mismatch, and its alert, sent once per audit record, would silence a real one later. The next run covers it.
            Instant to = clock.instant().minus(settleDelay);
            reconciliation.execute(to.minus(window), to);
        } catch (AuditUnavailableException e) {
            log.error("event=ledger_audit_reconciliation_unavailable reason={}", e.getMessage());
        } catch (RuntimeException e) {
            log.error("event=ledger_audit_reconciliation_failed", e);
        }
    }
}
