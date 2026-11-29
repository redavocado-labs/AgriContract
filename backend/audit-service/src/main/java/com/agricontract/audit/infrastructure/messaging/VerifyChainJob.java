package com.agricontract.audit.infrastructure.messaging;

import com.agricontract.audit.application.port.TransactionRunner;
import com.agricontract.audit.application.usecase.VerifyAuditChainUseCase;
import com.agricontract.audit.domain.repository.AuditRecordRepository;
import com.agricontract.eventing.EventEnvelope;
import com.agricontract.eventing.outbox.OutboxWriter;
import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

@Component
@Slf4j
public class VerifyChainJob {

    private static final String DIGEST = "notification.audit_digest_requested";
    private static final String FAILURE = "notification.audit_failure_requested";

    private record Recipient(@JsonInclude(JsonInclude.Include.ALWAYS) String userId, String email, String role) {
    }

    private final VerifyAuditChainUseCase verifier;
    private final AuditRecordRepository records;
    private final TransactionRunner transactions;
    private final OutboxWriter outbox;
    private final Clock clock;
    private final List<Recipient> buyers;
    private final List<Recipient> failureRecipients;

    public VerifyChainJob(VerifyAuditChainUseCase verifier, AuditRecordRepository records,
                          TransactionRunner transactions, OutboxWriter outbox, Clock clock,
                          @Value("${audit.verify.admin-emails}") List<String> adminEmails,
                          @Value("${audit.verify.software-buyer-emails}") List<String> buyerEmails) {
        this.verifier = verifier;
        this.records = records;
        this.transactions = transactions;
        this.outbox = outbox;
        this.clock = clock;
        this.buyers = recipients(buyerEmails, "SOFTWARE_BUYER");
        this.failureRecipients = Stream.concat(recipients(adminEmails, "ADMIN").stream(), buyers.stream()).toList();
    }

    @Scheduled(cron = "${audit.verify.cron}", zone = "Asia/Ho_Chi_Minh")
    public void verify() {
        transactions.inTransaction(() -> {
            // MySQL's repeatable-read snapshot keeps the digest head within the records that were checked.
            var result = verifier.verifyGlobal();
            if (!result.valid()) {
                var first = result.violations().getFirst();
                publish(FAILURE, Map.of("recipients", failureRecipients, "failureSummary",
                        Map.of("recordId", first.recordId(), "reason", first.reason().name())));
            } else {
                records.latestHash().ifPresentOrElse(
                        head -> publish(DIGEST, Map.of("recipients", buyers, "recordHash", head)),
                        () -> log.info("event=audit_digest_skipped reason=empty_chain"));
            }
            return null;
        });
    }

    private void publish(String type, Map<String, Object> payload) {
        UUID eventId = UUID.randomUUID();
        outbox.append(new EventEnvelope(eventId, type, 1, clock.instant(), "audit-service", "SYSTEM",
                eventId.toString(), null, null, payload));
    }

    private static List<Recipient> recipients(List<String> emails, String role) {
        if (emails.isEmpty() || emails.stream().anyMatch(String::isBlank)) {
            throw new IllegalStateException("Configure at least one audit verify email for " + role);
        }
        return emails.stream().map(String::trim).distinct().map(email -> new Recipient(null, email, role)).toList();
    }
}
