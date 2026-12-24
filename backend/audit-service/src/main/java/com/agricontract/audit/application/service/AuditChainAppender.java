package com.agricontract.audit.application.service;

import com.agricontract.audit.application.dto.AuditIngestCommand;
import com.agricontract.audit.application.port.TransactionRunner;
import com.agricontract.audit.domain.model.AuditRecord;
import com.agricontract.audit.domain.model.ChainedAuditRecord;
import com.agricontract.audit.domain.model.StoredAuditRecord;
import com.agricontract.audit.domain.repository.AuditRecordRepository;

import java.time.Clock;
import java.util.Optional;
import java.util.UUID;

/**
 * The one place that adds a record to the chain. One transaction (the caller's when there is one): take the chain lock,
 * dedup by sourceEventId, read both chain tails, hash, insert. Used by the ingest and by the ADMIN reads that record
 * themselves (AUDIT_VIEWED). Built by its users from their own ports.
 */
public class AuditChainAppender {

    private final AuditRecordRepository records;
    private final TransactionRunner transactions;
    private final Clock clock;

    public AuditChainAppender(AuditRecordRepository records, TransactionRunner transactions, Clock clock) {
        this.records = records;
        this.transactions = transactions;
        this.clock = clock;
    }

    /**
     * What happened to {@code record}: inserted, or the record that was already there ({@code existing}, null when it
     * vanished, which cannot happen append-only).
     */
    public record Outcome(AuditRecord record, boolean inserted, StoredAuditRecord existing) {
    }

    public Outcome append(AuditIngestCommand command) {
        AuditRecord record = new AuditRecord(UUID.randomUUID().toString(), command.subjectType(),
                command.subjectId(), command.sourceType(), command.sourceEventType(), command.sourceEventId(),
                command.causationId(), command.correlationId(), command.sourceHash(), command.occurredAt(),
                command.content(), clock.instant());
        return transactions.inTransaction(() -> chainedInsert(record));
    }

    private Outcome chainedInsert(AuditRecord record) {
        records.lockChain();
        Optional<StoredAuditRecord> existing = records.findBySourceEventId(record.sourceEventId());
        if (existing.isPresent()) {
            return new Outcome(record, false, existing.get());
        }
        String prevGlobal = records.latestHash().orElse(null);
        String prevSubject = records.latestHash(record.subjectType(), record.subjectId()).orElse(null);
        if (records.insert(ChainedAuditRecord.chain(record, prevGlobal, prevSubject))) {
            return new Outcome(record, true, null);
        }
        // Lost to a duplicate key despite the lock (e.g. a writer that bypasses it): still just a replay.
        return new Outcome(record, false, records.findBySourceEventId(record.sourceEventId()).orElse(null));
    }
}
