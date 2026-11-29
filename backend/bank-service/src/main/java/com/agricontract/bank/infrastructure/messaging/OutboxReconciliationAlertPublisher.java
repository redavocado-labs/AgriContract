package com.agricontract.bank.infrastructure.messaging;

import com.agricontract.bank.application.dto.AuditedMilestone;
import com.agricontract.bank.application.port.ReconciliationAlertPublisher;
import com.agricontract.bank.application.port.TransactionRunner;
import com.agricontract.bank.domain.model.EntryType;
import com.agricontract.eventing.EventEnvelope;
import com.agricontract.eventing.outbox.OutboxWriter;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Slf4j
@Component
public class OutboxReconciliationAlertPublisher implements ReconciliationAlertPublisher {
    public static final String EVENT_TYPE = "notification.reconciliation_mismatch_requested";
    private static final BigDecimal ZERO = new BigDecimal("0.00");

    private final OutboxWriter outbox;
    private final TransactionRunner transactions;
    private final Clock clock;
    private final List<Map<String, Object>> recipients;
    private final Counter mismatches;

    public OutboxReconciliationAlertPublisher(OutboxWriter outbox, TransactionRunner transactions, Clock clock,
                                               MeterRegistry registry,
                                               @Value("${bank.reconciliation.admin-emails}") List<String> adminEmails) {
        this.outbox = outbox;
        this.transactions = transactions;
        this.clock = clock;
        this.recipients = adminEmails.stream().map(String::strip).filter(email -> !email.isEmpty()).distinct()
                .map(OutboxReconciliationAlertPublisher::adminRecipient).toList();
        this.mismatches = registry.counter("bank.ledger.audit.reconciliation.mismatches");
    }

    @Override
    public void mismatch(String contractId, AuditedMilestone record, Map<EntryType, BigDecimal> amounts) {
        Map<EntryType, Map<String, String>> legs = new EnumMap<>(EntryType.class);
        record.expectedAmounts().forEach((type, expected) -> legs.put(type, Map.of(
                "expected", expected.toPlainString(), "ledger", amounts.getOrDefault(type, ZERO).toPlainString())));

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("milestoneId", record.milestoneId());
        summary.put("auditRecordId", record.recordId());
        summary.put("legs", legs);

        if (!recipients.isEmpty()) {
            // A unique event_id arbitrates concurrent runs and keeps the alert deduplicated after publication.
            String key = EVENT_TYPE + "/" + contractId + "/" + record.milestoneId() + "/" + record.recordId();
            UUID eventId = UUID.nameUUIDFromBytes(key.getBytes(StandardCharsets.UTF_8));
            EventEnvelope envelope = new EventEnvelope(eventId, EVENT_TYPE, 1, clock.instant(), "bank-service",
                    contractId, record.correlationId().toString(), record.sourceEventId().toString(), null,
                    Map.of("contractId", contractId, "recipients", recipients, "mismatchSummary", summary));
            try {
                transactions.inTransaction(() -> {
                    outbox.append(envelope);
                    return null;
                });
            } catch (DuplicateKeyException e) {
                return;
            }
        }

        mismatches.increment();
        log.error("event=ledger_audit_mismatch contractId={} milestoneId={} auditRecordId={} legs={} adminEmailConfigured={}",
                contractId, record.milestoneId(), record.recordId(), legs, !recipients.isEmpty());
    }

    private static Map<String, Object> adminRecipient(String email) {
        Map<String, Object> recipient = new LinkedHashMap<>();
        recipient.put("userId", null);
        recipient.put("email", email);
        recipient.put("role", "ADMIN");
        return recipient;
    }
}
