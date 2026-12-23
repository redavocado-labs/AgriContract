package com.agricontract.bank.infrastructure.config;

import com.agricontract.bank.application.port.AuditMilestoneReader;
import com.agricontract.bank.application.port.ReconciliationAlertPublisher;
import com.agricontract.bank.application.port.ReconciliationLedgerReader;
import com.agricontract.bank.application.usecase.ReconcileLedgerWithAudit;
import com.agricontract.bank.infrastructure.scheduling.LedgerAuditReconciliationJob;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.task.ThreadPoolTaskSchedulerBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

import java.time.Clock;
import java.time.Duration;

@Configuration(proxyBeanMethods = false)
public class ReconciliationConfiguration {
    @Bean
    LedgerAuditReconciliationJob ledgerAuditReconciliationJob(ReconciliationLedgerReader ledger,
            AuditMilestoneReader audit, ReconciliationAlertPublisher alerts, Clock clock,
            @Value("${bank.reconciliation.window}") Duration window,
            @Value("${bank.reconciliation.settle-delay}") Duration settleDelay) {
        return new LedgerAuditReconciliationJob(new ReconcileLedgerWithAudit(ledger, audit, alerts), clock, window,
                settleDelay);
    }

    // Keep the default scheduler for the bank outbox and DLQ monitor when audit requests are slow.
    @Bean
    ThreadPoolTaskScheduler taskScheduler(ThreadPoolTaskSchedulerBuilder builder) {
        return builder.build();
    }

    @Bean
    ThreadPoolTaskScheduler ledgerAuditScheduler(ThreadPoolTaskSchedulerBuilder builder) {
        return builder.poolSize(1).threadNamePrefix("ledger-audit-").build();
    }
}
