package com.agricontract.audit.application.usecase;

import com.agricontract.audit.application.dto.AuditIngestCommand;
import com.agricontract.audit.application.port.TransactionRunner;
import com.agricontract.audit.application.service.AuditChainAppender;
import com.agricontract.audit.domain.model.AuditRecord;
import com.agricontract.audit.domain.model.StoredAuditRecord;
import com.agricontract.audit.domain.repository.AuditRecordRepository;
import lombok.extern.slf4j.Slf4j;

import java.time.Clock;

/**
 * Source event to one append-only, hash-chained audit record ({@link AuditChainAppender}; the record itself is the
 * inbox entry). A repeat is a no-op, never an error, never a second row; a repeat whose content differs is still not
 * applied and is logged as a warning. Wired as a bean in infrastructure.config (no Spring annotation here).
 */
@Slf4j
public class IngestAuditEventUseCaseImpl implements IngestAuditEventUseCase {

    private final AuditChainAppender chain;

    public IngestAuditEventUseCaseImpl(AuditRecordRepository records, TransactionRunner transactions, Clock clock) {
        this.chain = new AuditChainAppender(records, transactions, clock);
    }

    @Override
    public void execute(AuditIngestCommand command) {
        AuditChainAppender.Outcome outcome = chain.append(command);
        AuditRecord record = outcome.record();
        if (!outcome.inserted()) {
            if (outcome.existing() != null) {
                duplicate(record, outcome.existing());
            } else {
                log.info("event=audit_duplicate_ignored sourceEventId={}", record.sourceEventId());
            }
            return;
        }
        log.info("event=audit_record_ingested sourceType={} sourceEventId={} subjectType={} subjectId={}",
                record.sourceType(), record.sourceEventId(), record.subjectType(), record.subjectId());
    }

    private void duplicate(AuditRecord incoming, StoredAuditRecord stored) {
        log.info("event=audit_duplicate_ignored sourceEventId={}", incoming.sourceEventId());
        if (!stored.readable() || !stored.record().content().equals(incoming.content())) {
            log.warn("event=audit_duplicate_content_mismatch sourceEventId={} sourceType={}",
                    incoming.sourceEventId(), incoming.sourceType());
        }
    }
}
