package com.agricontract.rfq.infrastructure.messaging;

import com.agricontract.eventing.EventEnvelope;
import com.agricontract.eventing.EventEnvelopeCodec;
import com.agricontract.eventing.InvalidEnvelopeException;
import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

/** Manual payload parsing (Map&lt;String,Object&gt;), the queue pattern of the other services. Messages quote no values. */
final class EventPayloads {

    private static final Pattern UUID_PATTERN =
            Pattern.compile("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$");

    private EventPayloads() {
    }

    static EventEnvelope parse(EventEnvelopeCodec codec, byte[] body, String eventType, String producer) {
        EventEnvelope envelope;
        try {
            envelope = codec.parse(body);
        } catch (InvalidEnvelopeException | IllegalArgumentException e) {
            throw new InvalidEventPayloadException("Invalid event envelope");
        }
        if (!eventType.equals(envelope.eventType()) || !producer.equals(envelope.producer())
                || envelope.eventVersion() != 1) {
            throw new InvalidEventPayloadException("Unexpected event identity");
        }
        return envelope;
    }

    static UUID uuid(Map<String, Object> payload, String field) {
        if (!(payload.get(field) instanceof String text) || !UUID_PATTERN.matcher(text).matches()) {
            throw new InvalidEventPayloadException("Invalid " + field);
        }
        return UUID.fromString(text);
    }

    static UUID nullableUuid(Map<String, Object> payload, String field) {
        return payload.get(field) == null ? null : uuid(payload, field);
    }

    static BigDecimal positive(Map<String, Object> payload, String field) {
        if (!(payload.get(field) instanceof Number number)) {
            throw new InvalidEventPayloadException("Invalid " + field);
        }
        BigDecimal value = new BigDecimal(number.toString());
        if (value.signum() <= 0) {
            throw new InvalidEventPayloadException("Invalid " + field);
        }
        return value;
    }

    static String oneOf(Map<String, Object> payload, String field, java.util.Set<String> allowed) {
        if (!(payload.get(field) instanceof String text) || !allowed.contains(text)) {
            throw new InvalidEventPayloadException("Invalid " + field);
        }
        return text;
    }
}
