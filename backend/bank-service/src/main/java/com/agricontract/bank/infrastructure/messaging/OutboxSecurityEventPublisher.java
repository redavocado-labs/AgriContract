package com.agricontract.bank.infrastructure.messaging;

import com.agricontract.bank.application.dto.VerifierLockRequest;
import com.agricontract.bank.application.dto.VerifierLockRequest.Action;
import com.agricontract.bank.application.port.SecurityEventPublisher;
import com.agricontract.eventing.EventEnvelope;
import com.agricontract.eventing.EventSubject;
import com.agricontract.eventing.correlation.CorrelationIds;
import com.agricontract.eventing.SubjectType;
import com.agricontract.eventing.outbox.OutboxWriter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Component
public class OutboxSecurityEventPublisher implements SecurityEventPublisher {
    private static final String SYSTEM = "SYSTEM";
    private static final EventSubject SYSTEM_SUBJECT = new EventSubject(SubjectType.SYSTEM, SYSTEM);

    private final OutboxWriter outbox;
    private final String adminEmail;
    private final String verifierEmail;

    public OutboxSecurityEventPublisher(OutboxWriter outbox,
                                       @Value("${bank.external-verifier.admin-email}") String adminEmail,
                                       @Value("${bank.external-verifier.contact-email}") String verifierEmail) {
        this.outbox = outbox;
        this.adminEmail = adminEmail;
        this.verifierEmail = verifierEmail;
    }

    public void keyRegistered(String fingerprint, String recipientEmail, Instant now) {
        // The mail below is derived from the event, so both take the request's id here (D185).
        String correlation = CorrelationIds.current().orElseGet(() -> UUID.randomUUID().toString());
        Map<String, Object> payload = new HashMap<>();
        payload.put("publicKeyFingerprint", fingerprint);
        payload.put("rotationSignedByOldKey", null);

        UUID registered = publish("bank.verifier_key_registered", now, correlation, null, SYSTEM_SUBJECT, payload);
        publish("notification.verifier_key_anchor_requested", now, correlation, registered.toString(), null,
                Map.of("recipientEmail", recipientEmail, "publicKeyFingerprint", fingerprint));
    }

    @Override
    public void lockChanged(VerifierLockRequest request, String verifierOrgId, Instant now) {
        String requestId = request.nonce().toString();
        String action = request.action() == Action.LOCK ? "LOCKED" : "UNLOCKED";
        publish("bank.security_lock_changed", now, requestId, requestId, SYSTEM_SUBJECT,
                Map.of("action", action, "verifierOrgId", verifierOrgId, "reason", request.reason(),
                        "signedPayload", request.signedPayload()));
        publish("notification.security_lock_changed_requested", now, requestId, requestId, null,
                Map.of("recipients", List.of(recipient(adminEmail, "ADMIN"), recipient(verifierEmail, "SOFTWARE_BUYER")),
                        "action", action, "reason", request.reason(), "timestamp", now.toString()));
    }

    private static Map<String, Object> recipient(String email, String role) {
        Map<String, Object> recipient = new HashMap<>();
        recipient.put("userId", null);
        recipient.put("email", email);
        recipient.put("role", role);
        return recipient;
    }

    private UUID publish(String type, Instant now, String correlation, String cause, EventSubject subject,
                         Map<String, Object> payload) {
        UUID eventId = UUID.randomUUID();
        outbox.append(new EventEnvelope(eventId, type, 1, now, OutboxLedgerResultPublisher.PRODUCER,
                SYSTEM, correlation, cause, subject, payload));
        return eventId;
    }
}
