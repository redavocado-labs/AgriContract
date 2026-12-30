package com.agricontract.eventing.deadletter;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;

import java.io.IOException;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** A message as it came out of {@code <queue>.dlq}. The envelope fields are null when they cannot be read. */
record DeadMessage(String queue, String originalRoutingKey, String eventId, String eventType, String correlationId,
                   String occurredAt, byte[] body, String properties, Instant failedAt) {

    /** A replayed message has its queue name as routing key; this header keeps the key it was published with. */
    static final String ORIGINAL_ROUTING_KEY_HEADER = "x-original-routing-key";
    static final String DLQ_SUFFIX = ".dlq";

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final Pattern UUID =
            Pattern.compile("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$");
    private static final Pattern RFC_3339 =
            Pattern.compile("^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(\\.\\d+)?(Z|[+-]\\d{2}:\\d{2})$");

    static DeadMessage from(Message message, Instant now) {
        MessageProperties received = message.getMessageProperties();
        String dlq = received.getConsumerQueue();
        String queue = dlq.substring(0, dlq.length() - DLQ_SUFFIX.length());
        String routingKey = received.getHeader(ORIGINAL_ROUTING_KEY_HEADER) instanceof String original
                ? original : received.getReceivedRoutingKey();
        // Read leniently: a message off the envelope contract can be replayed once its consumer is fixed, if it has
        // an eventId.
        JsonNode envelope = envelope(message.getBody());
        String eventId = text(envelope, "eventId", 36);
        return new DeadMessage(queue, routingKey == null ? "" : routingKey,
                eventId != null && UUID.matcher(eventId).matches() ? eventId.toLowerCase() : null,
                text(envelope, "eventType", 255), text(envelope, "correlationId", 255), dateTime(envelope),
                message.getBody(), StoredProperties.toJson(received), failedAt(received, now));
    }

    private static JsonNode envelope(byte[] body) {
        try {
            JsonNode tree = JSON.readTree(body);
            return tree != null ? tree : JSON.nullNode();
        } catch (IOException e) {
            return JSON.nullNode();
        }
    }

    private static String text(JsonNode envelope, String field, int max) {
        String value = envelope.path(field).textValue();
        return value == null || value.isEmpty() || value.codePointCount(0, value.length()) > max ? null : value;
    }

    private static String dateTime(JsonNode envelope) {
        String value = text(envelope, "occurredAt", 64);
        try {
            if (value == null || !RFC_3339.matcher(value).matches()) {
                return null;
            }
            OffsetDateTime.parse(value);
            return value;
        } catch (DateTimeException e) {
            return null;
        }
    }

    /** x-death[0] is the latest death. */
    private static Instant failedAt(MessageProperties received, Instant now) {
        return received.getHeader("x-death") instanceof List<?> deaths && !deaths.isEmpty()
                && deaths.get(0) instanceof Map<?, ?> latest && latest.get("time") instanceof Date time
                ? time.toInstant() : now;
    }
}
