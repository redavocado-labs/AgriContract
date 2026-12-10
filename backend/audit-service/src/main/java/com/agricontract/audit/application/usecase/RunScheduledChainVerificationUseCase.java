package com.agricontract.audit.application.usecase;

import com.agricontract.audit.application.port.AuditNotificationPublisher;
import com.agricontract.audit.application.port.TransactionRunner;
import com.agricontract.audit.domain.repository.AuditRecordRepository;
import lombok.extern.slf4j.Slf4j;

/**
 * Daily global chain check: a broken chain notifies ADMIN and the software buyers, an intact one sends the buyers the
 * head hash. One transaction, so MySQL's repeatable-read snapshot keeps the digest head within the records checked.
 * Wired in infrastructure.config.
 */
@Slf4j
public class RunScheduledChainVerificationUseCase {

    private final VerifyAuditChainUseCase verifier;
    private final AuditRecordRepository records;
    private final TransactionRunner transactions;
    private final AuditNotificationPublisher notifications;

    public RunScheduledChainVerificationUseCase(VerifyAuditChainUseCase verifier, AuditRecordRepository records,
                                                TransactionRunner transactions,
                                                AuditNotificationPublisher notifications) {
        this.verifier = verifier;
        this.records = records;
        this.transactions = transactions;
        this.notifications = notifications;
    }

    public void execute() {
        transactions.inTransaction(() -> {
            var result = verifier.verifyGlobal();
            if (!result.valid()) {
                var first = result.violations().getFirst();
                notifications.chainBroken(first.recordId(), first.reason().name());
            } else {
                records.latestHash().ifPresentOrElse(notifications::digest,
                        () -> log.info("event=audit_digest_skipped reason=empty_chain"));
            }
            return null;
        });
    }
}
