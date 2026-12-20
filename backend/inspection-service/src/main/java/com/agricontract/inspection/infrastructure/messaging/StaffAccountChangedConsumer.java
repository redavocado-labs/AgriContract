package com.agricontract.inspection.infrastructure.messaging;

import com.agricontract.eventing.EventEnvelopeCodec;
import com.agricontract.eventing.InvalidEnvelopeException;
import com.agricontract.inspection.application.dto.StaffAccountChangedCommand;
import com.agricontract.inspection.application.dto.StaffAccountChangedCommand.Action;
import com.agricontract.inspection.application.exception.InvalidEventPayloadException;
import com.agricontract.inspection.application.usecase.HandleLevel15AssignmentCommand;
import com.agricontract.inspection.infrastructure.config.AssignmentRabbitConfiguration;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.io.IOException;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class StaffAccountChangedConsumer {
    private static final Set<String> REQUIRED = Set.of("userId", "role", "action", "actorUserId", "reason", "occurredAt");
    private static final Set<String> ROLES = Set.of("OPERATOR", "ARBITRATOR", "INSPECTOR", "ADMIN");
    private static final String EXPIRY = "authorizationExpiresAt";
    private static final JsonMapper MAPPER = JsonMapper.builder()
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .build();
    private final EventEnvelopeCodec codec;
    private final HandleLevel15AssignmentCommand assignments;

    @RabbitListener(queues = AssignmentRabbitConfiguration.STAFF_QUEUE)
    public void accept(Message message) {
        StaffAccountChangedCommand command;
        try {
            command = parse(message.getBody());
        } catch (IOException | InvalidEnvelopeException | IllegalArgumentException | DateTimeException failure) {
            throw new InvalidEventPayloadException("Invalid staff account event; inspect the restricted DLQ");
        }
        assignments.staffChanged(command);
    }

    private StaffAccountChangedCommand parse(byte[] json) throws IOException {
        if (!(MAPPER.readTree(json) instanceof ObjectNode wire)) {
            throw new IllegalArgumentException("Expected event object");
        }
        // The USER subject is planned in the frozen envelope. Validate it at this boundary
        // while the shared codec still uses the frozen SubjectType enum.
        var subject = wire.remove("subject");
        String subjectId = null;
        if (subject != null) {
            if (!subject.isObject() || subject.size() != 2 || !"USER".equals(subject.path("type").textValue())) {
                throw new IllegalArgumentException("Invalid staff subject");
            }
            subjectId = uuid(subject.path("id").textValue());
        }
        var event = codec.parse(MAPPER.writeValueAsBytes(wire));
        if (!AssignmentRabbitConfiguration.STAFF_KEY.equals(event.eventType())
                || !"user-service".equals(event.producer()) || event.eventVersion() != 1) {
            throw new IllegalArgumentException("Unexpected staff event");
        }
        var payload = event.payload();
        if (!payload.keySet().containsAll(REQUIRED) || payload.size() != REQUIRED.size() + (payload.containsKey(EXPIRY) ? 1 : 0)) {
            throw new IllegalArgumentException("Invalid staff payload");
        }
        String userId = uuid(payload.get("userId"));
        uuid(payload.get("actorUserId"));
        String role = text(payload.get("role"));
        if (!ROLES.contains(role) || (subjectId != null && !subjectId.equals(userId))) {
            throw new IllegalArgumentException("Invalid staff identity");
        }
        Action action = Action.valueOf(text(payload.get("action")));
        validateReason(action, payload.get("reason"));
        instant(payload.get("occurredAt"));
        Instant expiry = payload.get(EXPIRY) == null ? null : instant(payload.get(EXPIRY));
        if (action == Action.LICENCE_SHORTENED && (!"INSPECTOR".equals(role) || expiry == null)) {
            throw new IllegalArgumentException("Missing inspector licence expiry");
        }
        String correlationId;
        try {
            correlationId = uuid(event.correlationId());
        } catch (IllegalArgumentException invalid) {
            correlationId = event.eventId().toString();
        }
        return new StaffAccountChangedCommand(event.eventId(), event.eventType(), correlationId, userId, role, action, expiry);
    }

    private static Instant instant(Object value) {
        return OffsetDateTime.parse(text(value)).toInstant();
    }

    private static void validateReason(Action action, Object value) {
        if (action == Action.CREATED) {
            if (value != null) throw new IllegalArgumentException("Invalid staff reason");
        } else {
            String reason = text(value);
            if (reason.codePointCount(0, reason.length()) > 1000) {
                throw new IllegalArgumentException("Invalid staff reason");
            }
        }
    }

    private static String text(Object value) {
        if (!(value instanceof String string) || string.isBlank()) {
            throw new IllegalArgumentException("Expected text field");
        }
        return string;
    }

    private static String uuid(Object value) {
        String text = text(value);
        String canonical = UUID.fromString(text).toString();
        if (!canonical.equalsIgnoreCase(text)) {
            throw new IllegalArgumentException("Invalid UUID");
        }
        return canonical;
    }
}
