package com.agricontract.audit.application.usecase;

import com.agricontract.audit.application.exception.AuditTrailNotFoundException;
import com.agricontract.audit.domain.model.StoredAuditRecord;
import com.agricontract.audit.domain.model.SubjectType;
import com.agricontract.audit.domain.repository.AuditRecordRepository;

import java.time.Instant;
import java.util.List;

/** Reads of one contract's records for the external verifier and bank reconciliation. Wired in infrastructure.config. */
public class ReadContractAuditRecordsUseCase {

    private final AuditRecordRepository records;

    public ReadContractAuditRecordsUseCase(AuditRecordRepository records) {
        this.records = records;
    }

    public String latestHash(String contractId) {
        return records.latestHash(SubjectType.CONTRACT, contractId)
                .orElseThrow(() -> new AuditTrailNotFoundException(contractId));
    }

    public List<String> contractIds(String sourceType, Instant from, Instant to) {
        return records.findContractIds(sourceType, from, to);
    }

    public List<StoredAuditRecord> records(String contractId, String sourceType, Instant from, Instant to) {
        return records.findContractRecords(contractId, sourceType, from, to);
    }
}
