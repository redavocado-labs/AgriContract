package com.agricontract.audit.infrastructure.web;

import com.agricontract.audit.application.usecase.ReadContractAuditRecordsUseCase;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.List;

@RestController
@RequiredArgsConstructor
public class InternalAuditRecordsController {

    private final ReadContractAuditRecordsUseCase records;

    @GetMapping("/internal/v1/audit/records")
    public List<ReconciliationAuditRecord> findRecords(@RequestParam String contractId,
            @RequestParam(required = false) String sourceType, @RequestParam(required = false) String from,
            @RequestParam(required = false) String to) {
        String id = AuditTrailController.uuid(contractId);
        if ((from == null) != (to == null)) {
            throw AuditApiException.invalid("from and to must be supplied together");
        }
        Instant start = parseDateTime(from);
        Instant end = parseDateTime(to);
        if (start != null && !start.isBefore(end)) {
            throw AuditApiException.invalid("from must be before to");
        }
        return records.records(id, sourceType, start, end).stream()
                .map(ReconciliationAuditRecord::from).toList();
    }

    /** Where the ledger reconciliation starts: contracts that audit knows, even when the ledger has lost them. */
    @GetMapping("/internal/v1/audit/contract-ids")
    public List<String> findContractIds(@RequestParam(required = false) String sourceType,
            @RequestParam(required = false) String from, @RequestParam(required = false) String to) {
        if (sourceType == null || sourceType.isBlank() || sourceType.length() > 50) {
            throw AuditApiException.invalid("sourceType is required, at most 50 characters");
        }
        if (from == null || to == null) {
            throw AuditApiException.invalid("from and to are required");
        }
        Instant start = parseDateTime(from);
        Instant end = parseDateTime(to);
        if (!start.isBefore(end)) {
            throw AuditApiException.invalid("from must be before to");
        }
        return records.contractIds(sourceType, start, end);
    }

    private static Instant parseDateTime(String value) {
        if (value == null) {
            return null;
        }
        try {
            return OffsetDateTime.parse(value).toInstant();
        } catch (DateTimeParseException e) {
            throw AuditApiException.invalid("from and to must be ISO-8601 date-times with an offset");
        }
    }
}
