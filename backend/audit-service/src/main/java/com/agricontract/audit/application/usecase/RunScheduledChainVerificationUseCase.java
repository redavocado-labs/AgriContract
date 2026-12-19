package com.agricontract.audit.application.usecase;

import com.agricontract.audit.application.dto.DocumentSigningCertificate;
import com.agricontract.audit.application.port.AuditNotificationPublisher;
import com.agricontract.audit.application.port.TransactionRunner;
import com.agricontract.audit.domain.model.StoredAuditRecord;
import com.agricontract.audit.domain.model.SubjectType;
import com.agricontract.audit.domain.repository.AuditRecordRepository;
import lombok.extern.slf4j.Slf4j;

import java.util.Optional;

/**
 * Scheduled global chain check: a broken chain notifies ADMIN and the software buyers, an intact one sends the buyers
 * the head hash. The configured PDF signing key must also be the one the chain registered (hash-chain §4.7, D154):
 * another key is a failure too, alerted the same way and with no digest. One transaction, so MySQL's repeatable-read
 * snapshot keeps the digest head within the records checked. Wired in infrastructure.config.
 */
@Slf4j
public class RunScheduledChainVerificationUseCase {

    static final String KEY_MISMATCH = RegisterDocumentSigningKeyUseCase.KEY_MISMATCH;
    static final String KEY_NOT_REGISTERED = "DOCUMENT_SIGNING_KEY_NOT_REGISTERED";

    private final VerifyAuditChainUseCase verifier;
    private final AuditRecordRepository records;
    private final TransactionRunner transactions;
    private final AuditNotificationPublisher notifications;
    private final DocumentSigningCertificate signingCertificate;

    public RunScheduledChainVerificationUseCase(VerifyAuditChainUseCase verifier, AuditRecordRepository records,
                                                TransactionRunner transactions,
                                                AuditNotificationPublisher notifications,
                                                DocumentSigningCertificate signingCertificate) {
        this.verifier = verifier;
        this.records = records;
        this.transactions = transactions;
        this.notifications = notifications;
        this.signingCertificate = signingCertificate;
    }

    public void execute() {
        transactions.inTransaction(() -> {
            var result = verifier.verifyGlobal();
            boolean keyMatches = signingKeyMatches();
            if (!result.valid()) {
                var first = result.violations().getFirst();
                notifications.chainBroken(first.recordId(), first.reason().name());
            } else if (keyMatches) {
                records.latestHash().ifPresentOrElse(notifications::digest,
                        () -> log.info("event=audit_digest_skipped reason=empty_chain"));
            }
            return null;
        });
    }

    /** Alerts and returns false when the configured key is not the registered one. */
    private boolean signingKeyMatches() {
        Optional<StoredAuditRecord> registered = records.findFirst(SubjectType.SYSTEM,
                RegisterDocumentSigningKeyUseCase.SYSTEM, RegisterDocumentSigningKeyUseCase.SOURCE_TYPE);
        String configured = signingCertificate.fingerprint();
        if (registered.isEmpty()) {
            log.warn("event=document_signing_key_check_failed reason={} configuredFingerprint={}",
                    KEY_NOT_REGISTERED, configured);
            notifications.signingKeyMismatch(KEY_NOT_REGISTERED, null, null, configured);
            return false;
        }
        String recorded = RegisterDocumentSigningKeyUseCase.recordedFingerprint(registered.get());
        if (configured.equals(recorded)) {
            return true;
        }
        log.warn("event=document_signing_key_check_failed reason={} recordId={} registeredFingerprint={}"
                + " configuredFingerprint={}", KEY_MISMATCH, registered.get().recordId(), recorded, configured);
        notifications.signingKeyMismatch(KEY_MISMATCH, registered.get().recordId(), recorded, configured);
        return false;
    }
}
