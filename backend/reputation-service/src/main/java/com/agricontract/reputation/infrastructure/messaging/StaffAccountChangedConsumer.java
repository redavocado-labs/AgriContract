package com.agricontract.reputation.infrastructure.messaging;

import com.agricontract.eventing.EventEnvelopeCodec;
import com.agricontract.eventing.InvalidEnvelopeException;
import com.agricontract.reputation.application.usecase.ManageGovernanceActions;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.time.OffsetDateTime;
import java.time.DateTimeException;
import java.util.Set;
import java.util.UUID;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import static com.agricontract.reputation.infrastructure.config.RabbitConfiguration.STAFF_CHANGED;
import static com.agricontract.reputation.infrastructure.config.RabbitConfiguration.STAFF_QUEUE;

@Component
public class StaffAccountChangedConsumer {
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Set<String> REQUIRED = Set.of("userId", "role", "action", "actorUserId", "reason", "occurredAt");
    private static final Set<String> ALLOWED = Set.of("userId", "role", "action", "actorUserId", "reason", "occurredAt", "authorizationExpiresAt");
    private final EventEnvelopeCodec codec;
    private final ManageGovernanceActions actions;

    public StaffAccountChangedConsumer(EventEnvelopeCodec codec, ManageGovernanceActions actions) {
        this.codec = codec;
        this.actions = actions;
    }

    @RabbitListener(queues = STAFF_QUEUE)
    public void accept(Message message) {
        UUID eventId;
        UUID userId;
        boolean locked;
        try {
            var body = message.getBody();
            var event = codec.parse(body);
            var tree = JSON.readTree(body);
            id(tree.path("eventId").textValue());
            timestamp(tree.path("occurredAt").textValue());
            if (!STAFF_CHANGED.equals(event.eventType()) || !"user-service".equals(event.producer()) || event.eventVersion() != 1)
                throw new IllegalArgumentException();
            var p = event.payload();
            if (!p.keySet().containsAll(REQUIRED) || !ALLOWED.containsAll(p.keySet())) throw new IllegalArgumentException();
            userId = id(p.get("userId"));
            if (event.subject() != null && !userId.toString().equalsIgnoreCase(event.subject().id())) throw new IllegalArgumentException();
            id(p.get("actorUserId"));
            if (!(p.get("role") instanceof String role) || !Set.of("OPERATOR", "ARBITRATOR", "INSPECTOR", "ADMIN").contains(role)) throw new IllegalArgumentException();
            if (!(p.get("action") instanceof String action) || !Set.of("CREATED", "LOCKED", "UNLOCKED", "LICENCE_SHORTENED").contains(action)) throw new IllegalArgumentException();
            var reason = p.get("reason");
            if (reason != null && (!(reason instanceof String s) || s.codePointCount(0, s.length()) > 1000)) throw new IllegalArgumentException();
            if (!"CREATED".equals(p.get("action")) && (!(reason instanceof String s) || s.isBlank())) throw new IllegalArgumentException();
            timestamp(p.get("occurredAt"));
            if (p.get("authorizationExpiresAt") != null) timestamp(p.get("authorizationExpiresAt"));
            eventId = event.eventId();
            locked = "LOCKED".equals(p.get("action"));
        } catch (InvalidEnvelopeException | IOException | IllegalArgumentException | DateTimeException invalid) {
            throw new AmqpRejectAndDontRequeueException("Invalid staff account event");
        }
        actions.staffAccountChanged(eventId, userId, locked);
    }

    private static UUID id(Object value) {
        if (!(value instanceof String s) || s.length() != 36) throw new IllegalArgumentException();
        UUID id = UUID.fromString(s);
        if (!id.toString().equalsIgnoreCase(s)) throw new IllegalArgumentException();
        return id;
    }

    private static void timestamp(Object value) {
        if (!(value instanceof String s) || !s.matches("[0-9]{4}-[0-9]{2}-[0-9]{2}[Tt][0-9]{2}:[0-9]{2}:[0-9]{2}(?:\\.[0-9]+)?(?:[Zz]|[+-][0-9]{2}:[0-9]{2})"))
            throw new IllegalArgumentException();
        OffsetDateTime.parse(s);
    }
}
