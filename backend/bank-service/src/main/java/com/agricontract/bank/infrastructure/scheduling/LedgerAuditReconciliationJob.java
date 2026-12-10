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

    public LedgerAuditReconciliationJob(ReconcileLedgerWithAudit reconciliation, Clock clock, Duration window) {
        this.reconciliation = reconciliation;
        this.clock = clock;
        if (window.isNegative() || window.isZero()) {
            throw new IllegalArgumentException("bank.reconciliation.window must be positive");
        }
        this.window = window;
    }

    @Scheduled(cron = "${bank.reconciliation.cron}", zone = "UTC", scheduler = "ledgerAuditScheduler")
    public void run() {
        try {
            Instant to = clock.instant();
            reconciliation.execute(to.minus(window), to);
        } catch (AuditUnavailableException e) {
            log.error("event=ledger_audit_reconciliation_unavailable reason={}", e.getMessage());
        } catch (RuntimeException e) {
            log.error("event=ledger_audit_reconciliation_failed", e);
        }
    }
}
