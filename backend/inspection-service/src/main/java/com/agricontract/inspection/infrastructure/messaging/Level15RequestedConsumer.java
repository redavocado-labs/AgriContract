package com.agricontract.inspection.infrastructure.messaging;

import com.agricontract.inspection.application.dto.InspectionGoods;
import com.fasterxml.jackson.databind.ObjectReader;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.DeserializationFeature;
import java.math.BigDecimal;

import java.time.DateTimeException;
import java.time.OffsetDateTime;
import com.agricontract.eventing.EventEnvelope;
import com.agricontract.eventing.EventEnvelopeCodec;
import com.agricontract.eventing.InvalidEnvelopeException;
import com.agricontract.inspection.application.usecase.HandleLevel15AssignmentCommand;
import com.agricontract.inspection.application.dto.Level15AssignmentRequestedCommand;
import com.agricontract.inspection.application.dto.Level15AssignmentCancelledCommand;
import com.agricontract.inspection.application.exception.InvalidEventPayloadException;
import com.agricontract.inspection.infrastructure.config.AssignmentRabbitConfiguration;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class Level15RequestedConsumer {
    private static final Set<String> FIELDS = Set.of("contractId", "milestoneId", "reason",
            "reportDueBusinessDays", "initiatedByActorId", "requestedAt");
    private static final Set<String> ALLOWED_FIELDS = Set.of("contractId", "milestoneId", "reason",
            "reportDueBusinessDays", "initiatedByActorId", "requestedAt",
            "buyerOrganizationId", "sellerOrganizationId", "goods");
    private static final Set<String> REASONS = Set.of("DISPUTE_ROUTED", "MANDATORY_INSPECTION",
            "FORCE_MAJEURE_CONTEST", "DECISION_CONTESTED", "LEVEL2_BUFFER_EXPIRED");
    private static final ObjectReader SNAPSHOT_READER = new ObjectMapper()
            .readerFor(Map.class).with(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);
    private final EventEnvelopeCodec codec;
    private final HandleLevel15AssignmentCommand assignments;
    private final Level2RequestedHandler level2;

    @RabbitListener(queues = AssignmentRabbitConfiguration.QUEUE)
    public void accept(Message message) {
        EventEnvelope event;
        // One listener dispatches the shared queue; competing typed listeners would reject each other's commands.
        try {
            event = codec.parse(message.getBody());
            if ("inspection.level2_requested".equals(event.eventType())) {
                level2.accept(event);
                return;
            }
        } catch (InvalidEnvelopeException invalid) {
            throw new InvalidEventPayloadException("Invalid inspection command; inspect the restricted DLQ");
        }
        Level15AssignmentRequestedCommand command = null;
        String contract = null;
        String milestone = null;
        java.time.Instant cancelledAt = null;
        try {
            if (!"contract-service".equals(event.producer()) || event.eventVersion() != 1)
                throw new IllegalArgumentException("Unexpected assignment event");
            if (AssignmentRabbitConfiguration.KEY.equals(event.eventType())) {
                command = toCommand(event, message.getBody());
            } else if (AssignmentRabbitConfiguration.CANCEL_KEY.equals(event.eventType())) {
                var payload = event.payload();
                if (!payload.keySet().equals(Set.of("contractId", "milestoneId", "reason", "cancelledAt"))
                        || !Set.of("DISPUTE_CONCEDED", "DISPUTE_SETTLED").contains(text(payload.get("reason"))))
                    throw new IllegalArgumentException("Invalid cancellation payload");
                contract = id(payload.get("contractId"));
                milestone = id(payload.get("milestoneId"));
                cancelledAt = OffsetDateTime.parse(text(payload.get("cancelledAt"))).toInstant();
            } else throw new IllegalArgumentException("Unexpected assignment event");
        } catch (InvalidEnvelopeException | IllegalArgumentException | DateTimeException ex) {
            throw new InvalidEventPayloadException("Invalid Level 1.5 request; inspect the restricted DLQ");
        }
        // Dependency/database failures remain retryable and roll back the processed-event claim.
        String correlation = event.correlationId();
        try { id(correlation); } catch (IllegalArgumentException invalid) { correlation = event.eventId().toString(); }
        if (command != null) assignments.requested(command);
        else assignments.cancelled(new Level15AssignmentCancelledCommand(contract, milestone, cancelledAt,
                correlation, event.eventId(), event.eventType()));
    }

    private Level15AssignmentRequestedCommand toCommand(EventEnvelope event, byte[] body) {
        // The shared codec validates the envelope but materializes untyped decimals as doubles.
        // Recover the validated payload from its original bytes so signed quantities retain precision.
        Map<?, ?> payload;
        try {
            Map<?, ?> envelope = SNAPSHOT_READER.readValue(body);
            payload = (Map<?, ?>) envelope.get("payload");
        } catch (java.io.IOException invalid) { throw new IllegalArgumentException("Invalid snapshot payload"); }
        if (!payload.keySet().containsAll(FIELDS)
                || !ALLOWED_FIELDS.containsAll(payload.keySet())
                || !(payload.get("reportDueBusinessDays") instanceof Integer days)
                || days < 1 || days > 30 || !REASONS.contains(text(payload.get("reason"))))
            throw new IllegalArgumentException("Invalid assignment payload");
        OffsetDateTime.parse(text(payload.get("requestedAt")));
        String correlationId = event.correlationId();
        try {
            id(correlationId);
        } catch (IllegalArgumentException invalidCorrelation) {
            correlationId = event.eventId().toString();
        }
        return new Level15AssignmentRequestedCommand(id(payload.get("contractId")),
                id(payload.get("milestoneId")), days,
                payload.get("initiatedByActorId") == null ? null : id(payload.get("initiatedByActorId")),
                event.eventId(), correlationId, event.eventType(),
                payload.containsKey("buyerOrganizationId") ? id(payload.get("buyerOrganizationId")) : null,
                payload.containsKey("sellerOrganizationId") ? id(payload.get("sellerOrganizationId")) : null,
                payload.containsKey("goods") ? goods(payload.get("goods")) : null);
    }

    private static InspectionGoods goods(Object value) {
        var fields = object(value, Set.of("productName", "milestoneIndex", "committedQuantityKg", "issueType",
                "warehouseLocation", "qualityLimits"));
        var quality = object(fields.get("qualityLimits"), Set.of("type", "moisturePercent", "foreignMatterPercent", "blackBrokenBeansPercent"));
        if (!(fields.get("milestoneIndex") instanceof Integer index)) throw new IllegalArgumentException("Invalid milestone index");
        return new InspectionGoods(
                string(fields.get("productName")), index, number(fields.get("committedQuantityKg")),
                nullableString(fields.get("issueType")), nullableString(fields.get("warehouseLocation")),
                new InspectionGoods.QualityLimits(string(quality.get("type")),
                        number(quality.get("moisturePercent")), number(quality.get("foreignMatterPercent")), number(quality.get("blackBrokenBeansPercent"))));
    }
    private static Map<?, ?> object(Object value, Set<String> keys) {
        if (!(value instanceof Map<?, ?> map) || !map.keySet().equals(keys)) throw new IllegalArgumentException("Invalid snapshot object");
        return map;
    }
    private static BigDecimal number(Object value) {
        if (!(value instanceof Number)) throw new IllegalArgumentException("Invalid snapshot number");
        return new BigDecimal(value.toString());
    }
    private static String nullableString(Object value) { return value == null ? null : string(value); }
    private static String string(Object value) {
        if (!(value instanceof String s)) throw new IllegalArgumentException("Invalid snapshot string");
        return s;
    }

    private static String text(Object value) {
        if (!(value instanceof String text) || text.isBlank()) throw new IllegalArgumentException("Invalid field");
        return text;
    }

    private static String id(Object value) {
        String text = text(value);
        String canonical = UUID.fromString(text).toString();
        if (!canonical.equalsIgnoreCase(text)) throw new IllegalArgumentException("Invalid UUID");
        return canonical;
    }
}
