package com.agricontract.reputation.infrastructure.messaging;

import static com.agricontract.reputation.infrastructure.config.RabbitConfiguration.STRUCTURING_DETECTED;
import static com.agricontract.reputation.infrastructure.config.RabbitConfiguration.STRUCTURING_QUEUE;

import com.agricontract.eventing.EventEnvelope;
import com.agricontract.eventing.EventEnvelopeCodec;
import com.agricontract.eventing.InvalidEnvelopeException;
import com.agricontract.reputation.application.dto.Detection;
import com.agricontract.reputation.application.dto.PairId;
import com.agricontract.reputation.application.usecase.ManagePairRisk;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

@Component
public class StructuringDetectionConsumer {
    private static final Set<String> FIELDS = Set.of("buyerId", "sellerId", "contractIds",
            "nearThresholdCount", "windowStart", "windowEnd", "detectedAt");
    private static final ObjectMapper TREE_READER = new ObjectMapper();
    private static final Pattern DATE_TIME = Pattern.compile(
            "[0-9]{4}-[0-9]{2}-[0-9]{2}[Tt][0-9]{2}:[0-9]{2}:[0-9]{2}(?:\\.[0-9]+)?(?:[Zz]|[+-][0-9]{2}:[0-9]{2})");

    private final EventEnvelopeCodec codec;
    private final ManagePairRisk risk;

    public StructuringDetectionConsumer(EventEnvelopeCodec codec, ManagePairRisk risk) {
        this.codec = codec;
        this.risk = risk;
    }

    @RabbitListener(queues = STRUCTURING_QUEUE)
    public void accept(Message message) {
        Detection detection;
        try {
            detection = parse(message.getBody());
        } catch (InvalidEnvelopeException | IOException | IllegalArgumentException | DateTimeException invalid) {
            throw new AmqpRejectAndDontRequeueException("Invalid structuring detection event");
        }
        risk.detect(detection);
    }

    private Detection parse(byte[] body) throws IOException {
        EventEnvelope envelope = codec.parse(body);
        // The codec also accepts Jackson's binary UUID representation, which the wire schema excludes.
        var tree = TREE_READER.readTree(body);
        uuid(tree.path("eventId").textValue());
        timestamp(tree.path("occurredAt").textValue());
        if (!STRUCTURING_DETECTED.equals(envelope.eventType())
                || !"analytics-service".equals(envelope.producer()) || envelope.eventVersion() != 1) {
            throw invalid();
        }

        var payload = envelope.payload();
        if (!payload.keySet().containsAll(FIELDS) || payload.keySet().stream().anyMatch(
                key -> !FIELDS.contains(key) && !Set.of("buyerOrganizationId", "sellerOrganizationId").contains(key)) || !(payload.get("contractIds") instanceof List<?> contracts)
                || !(payload.get("nearThresholdCount") instanceof Integer count) || count < 1) {
            throw invalid();
        }
        for (String key : List.of("buyerOrganizationId", "sellerOrganizationId")) {
            if (payload.get(key) != null) uuid(payload.get(key));
        }
        contracts.forEach(StructuringDetectionConsumer::uuid);
        timestamp(payload.get("windowStart"));
        timestamp(payload.get("windowEnd"));
        var pair = new PairId(uuid(payload.get("buyerId")), uuid(payload.get("sellerId")));
        return new Detection(envelope.eventId(), pair, timestamp(payload.get("detectedAt")), count);
    }

    private static UUID uuid(Object value) {
        if (!(value instanceof String text) || text.length() != 36) throw invalid();
        var uuid = UUID.fromString(text);
        if (!uuid.toString().equalsIgnoreCase(text)) throw invalid();
        return uuid;
    }

    private static Instant timestamp(Object value) {
        if (!(value instanceof String text) || !DATE_TIME.matcher(text).matches()) throw invalid();
        return OffsetDateTime.parse(text).toInstant();
    }

    private static IllegalArgumentException invalid() {
        return new IllegalArgumentException("Invalid structuring detection payload");
    }
}
