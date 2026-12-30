package com.agricontract.eventing.deadletter;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;

import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * AMQP properties of a dead letter as the JSON of dead_letter.properties, with the same names as node-eventing. Not
 * userId (the broker checks it against the connection) nor expiration.
 */
final class StoredProperties {

    /** Added by RabbitMQ when it dead-letters; not part of the message that was published. */
    private static final Pattern DEATH_HEADERS = Pattern.compile("^x-(first-|last-)?death.*");
    private static final ObjectMapper JSON =
            new ObjectMapper().disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    private StoredProperties() {
    }

    static String toJson(MessageProperties received) {
        Map<String, Object> stored = new LinkedHashMap<>();
        stored.put("contentType", received.getContentType());
        stored.put("contentEncoding", received.getContentEncoding());
        stored.put("headers", received.getHeaders());
        stored.put("priority", received.getPriority());
        stored.put("correlationId", received.getCorrelationId());
        stored.put("replyTo", received.getReplyTo());
        stored.put("messageId", received.getMessageId());
        stored.put("timestamp", received.getTimestamp() == null ? null : received.getTimestamp().getTime());
        stored.put("type", received.getType());
        stored.put("appId", received.getAppId());
        stored.values().removeIf(Objects::isNull);
        try {
            return JSON.writeValueAsString(stored);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("AMQP properties could not be stored");
        }
    }

    /** The message to send again: the same bytes and headers, and the routing key it was first published with. */
    static Message toMessage(byte[] body, String properties, String originalRoutingKey) {
        JsonNode stored;
        try {
            stored = JSON.readTree(properties);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Stored AMQP properties could not be read");
        }
        MessageProperties sent = new MessageProperties();
        sent.setContentType(stored.path("contentType").textValue());
        sent.setContentEncoding(stored.path("contentEncoding").textValue());
        if (stored.hasNonNull("priority")) {
            sent.setPriority(stored.get("priority").intValue());
        }
        sent.setCorrelationId(stored.path("correlationId").textValue());
        sent.setReplyTo(stored.path("replyTo").textValue());
        sent.setMessageId(stored.path("messageId").textValue());
        if (stored.hasNonNull("timestamp")) {
            sent.setTimestamp(new Date(stored.get("timestamp").longValue()));
        }
        sent.setType(stored.path("type").textValue());
        sent.setAppId(stored.path("appId").textValue());
        sent.setDeliveryMode(MessageDeliveryMode.PERSISTENT);
        stored.path("headers").fields().forEachRemaining(header -> {
            if (!DEATH_HEADERS.matcher(header.getKey()).matches()) {
                sent.setHeader(header.getKey(), JSON.convertValue(header.getValue(), Object.class));
            }
        });
        sent.setHeader(DeadMessage.ORIGINAL_ROUTING_KEY_HEADER, originalRoutingKey);
        return new Message(body, sent);
    }
}
