package com.agricontract.bank.infrastructure.messaging;

import com.agricontract.bank.application.dto.StructuringPatternDetected;
import com.agricontract.bank.application.usecase.RecordSuspiciousReportUseCase;
import com.agricontract.bank.infrastructure.config.RabbitConfiguration;
import com.agricontract.eventing.EventEnvelope;
import com.agricontract.eventing.EventEnvelopeCodec;
import com.agricontract.eventing.InvalidEnvelopeException;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class StructuringPatternConsumer {

    private static final Set<String> FIELDS = Set.of("buyerId", "sellerId", "contractIds", "nearThresholdCount",
            "windowStart", "windowEnd", "detectedAt");
    private static final Instant MYSQL_MIN = Instant.parse("1000-01-01T00:00:00Z");
    private static final Instant MYSQL_END = Instant.parse("+10000-01-01T00:00:00Z");

    private final EventEnvelopeCodec codec;
    private final RecordSuspiciousReportUseCase useCase;

    @RabbitListener(queues = RabbitConfiguration.STRUCTURING_PATTERN_QUEUE)
    public void onStructuringPatternDetected(Message message) {
        useCase.execute(toCommand(message.getBody()));
    }

    private StructuringPatternDetected toCommand(byte[] body) {
        EventEnvelope envelope;
        try {
            envelope = codec.parse(body);
        } catch (InvalidEnvelopeException | IllegalArgumentException e) {
            throw new InvalidEventPayloadException("Malformed event envelope");
        }
        if (!RabbitConfiguration.STRUCTURING_PATTERN_KEY.equals(envelope.eventType())
                || !"analytics-service".equals(envelope.producer()) || envelope.eventVersion() != 1) {
            throw new InvalidEventPayloadException("Unexpected event type, producer or version");
        }
        Map<String, Object> payload = envelope.payload();
        if (!FIELDS.equals(payload.keySet())) {
            throw new InvalidEventPayloadException("Payload fields do not match analytics.structuring_pattern_detected");
        }
        if (!(payload.get("contractIds") instanceof List<?> contractIds)) {
            throw new InvalidEventPayloadException("contractIds must be an array");
        }
        Object count = payload.get("nearThresholdCount");
        if (!(count instanceof Integer || count instanceof Long) || ((Number) count).longValue() < 1) {
            throw new InvalidEventPayloadException("nearThresholdCount must be a positive integer");
        }
        return new StructuringPatternDetected(envelope.eventId().toString(), envelope.correlationId(),
                uuid(payload.get("buyerId"), "buyerId"), uuid(payload.get("sellerId"), "sellerId"),
                contractIds.stream().map(id -> uuid(id, "contractIds item")).toList(),
                ((Number) count).longValue(), instant(payload, "windowStart"), instant(payload, "windowEnd"),
                instant(payload, "detectedAt"));
    }

    private static String uuid(Object value, String field) {
        if (value instanceof String text) {
            try {
                String normalized = UUID.fromString(text).toString();
                if (normalized.equalsIgnoreCase(text)) {
                    return normalized;
                }
            } catch (IllegalArgumentException e) {
                throw new InvalidEventPayloadException(field + " is not a UUID");
            }
        }
        throw new InvalidEventPayloadException(field + " is not a UUID");
    }

    private static Instant instant(Map<String, Object> payload, String field) {
        if (payload.get(field) instanceof String text) {
            try {
                Instant value = Instant.parse(text);
                if (!value.isBefore(MYSQL_MIN) && value.isBefore(MYSQL_END)) {
                    return value;
                }
            } catch (DateTimeParseException e) {
                throw new InvalidEventPayloadException(field + " is not a date-time");
            }
        }
        throw new InvalidEventPayloadException(field + " is not a storable date-time");
    }
}
