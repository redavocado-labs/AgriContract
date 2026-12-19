package com.agricontract.audit.infrastructure.messaging;

import com.agricontract.audit.application.port.AuditNotificationPublisher;
import com.agricontract.eventing.EventEnvelope;
import com.agricontract.eventing.outbox.OutboxWriter;
import com.fasterxml.jackson.annotation.JsonInclude;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

@Component
public class OutboxAuditNotificationPublisher implements AuditNotificationPublisher {

    private static final String DIGEST = "notification.audit_digest_requested";
    private static final String FAILURE = "notification.audit_failure_requested";

    private record Recipient(@JsonInclude(JsonInclude.Include.ALWAYS) String userId, String email, String role) {
    }

    private final OutboxWriter outbox;
    private final Clock clock;
    private final List<Recipient> buyers;
    private final List<Recipient> failureRecipients;

    public OutboxAuditNotificationPublisher(OutboxWriter outbox, Clock clock,
                                            @Value("${audit.verify.admin-emails}") List<String> adminEmails,
                                            @Value("${audit.verify.software-buyer-emails}") List<String> buyerEmails) {
        this.outbox = outbox;
        this.clock = clock;
        this.buyers = recipients(buyerEmails, "SOFTWARE_BUYER");
        this.failureRecipients = Stream.concat(recipients(adminEmails, "ADMIN").stream(), buyers.stream()).toList();
    }

    @Override
    public void digest(String recordHash) {
        publish(DIGEST, Map.of("recipients", buyers, "recordHash", recordHash));
    }

    @Override
    public void chainBroken(String recordId, String reason) {
        publish(FAILURE, Map.of("recipients", failureRecipients, "failureSummary",
                Map.of("recordId", recordId, "reason", reason)));
    }

    @Override
    public void signingKeyMismatch(String reason, String recordId, String registeredFingerprint,
                                   String configuredFingerprint) {
        // failureSummary is a free object (contract) that notification-service shows whole in the mail.
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("reason", reason);
        summary.put("recordId", recordId);
        summary.put("registeredFingerprint", registeredFingerprint);
        summary.put("configuredFingerprint", configuredFingerprint);
        publish(FAILURE, Map.of("recipients", failureRecipients, "failureSummary", summary));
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
