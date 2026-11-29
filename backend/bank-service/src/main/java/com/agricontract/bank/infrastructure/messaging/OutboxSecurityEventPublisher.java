package com.agricontract.bank.infrastructure.messaging;

import com.agricontract.eventing.EventEnvelope;
import com.agricontract.eventing.EventSubject;
import com.agricontract.eventing.SubjectType;
import com.agricontract.eventing.outbox.OutboxWriter;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class OutboxSecurityEventPublisher {
    private static final String SYSTEM = "SYSTEM";
    private static final EventSubject SYSTEM_SUBJECT = new EventSubject(SubjectType.SYSTEM, SYSTEM);

    private final OutboxWriter outbox;

    public void keyRegistered(String fingerprint, String recipientEmail, Instant now) {
        String correlation = UUID.randomUUID().toString();
        Map<String, Object> payload = new HashMap<>();
        payload.put("publicKeyFingerprint", fingerprint);
        payload.put("rotationSignedByOldKey", null);

        UUID registered = publish("bank.verifier_key_registered", now, correlation, null, SYSTEM_SUBJECT, payload);
        publish("notification.verifier_key_anchor_requested", now, correlation, registered.toString(), null,
                Map.of("recipientEmail", recipientEmail, "publicKeyFingerprint", fingerprint));
    }

    private UUID publish(String type, Instant now, String correlation, String cause, EventSubject subject,
                         Map<String, Object> payload) {
        UUID eventId = UUID.randomUUID();
        outbox.append(new EventEnvelope(eventId, type, 1, now, OutboxLedgerResultPublisher.PRODUCER,
                SYSTEM, correlation, cause, subject, payload));
        return eventId;
    }
}
