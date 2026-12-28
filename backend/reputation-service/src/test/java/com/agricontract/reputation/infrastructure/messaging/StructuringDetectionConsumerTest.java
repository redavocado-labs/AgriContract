package com.agricontract.reputation.infrastructure.messaging;

import com.agricontract.eventing.EventEnvelopeCodec;
import com.agricontract.reputation.application.dto.Detection;
import com.agricontract.reputation.application.dto.PairId;
import com.agricontract.reputation.application.usecase.ManagePairRisk;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.dao.DataAccessResourceFailureException;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class StructuringDetectionConsumerTest {
    private final ManagePairRisk risk = mock(ManagePairRisk.class);
    private final StructuringDetectionConsumer consumer = new StructuringDetectionConsumer(new EventEnvelopeCodec(), risk);
    private final UUID eventId = UUID.randomUUID();
    private final PairId pair = new PairId(UUID.randomUUID(), UUID.randomUUID());

    @Test void usesOrderedPairPayloadTimestampAndAuthoritativeCount() {
        consumer.accept(ReputationFactConsumerTest.message(event()));

        verify(risk).detect(new Detection(eventId, pair, Instant.parse("2025-03-01T00:00:00Z"), 5));
    }

    @Test void acceptsOptionalOrganizations() {
        var input = event();
        payload(input).putNull("buyerOrganizationId").put("sellerOrganizationId", UUID.randomUUID().toString());
        consumer.accept(ReputationFactConsumerTest.message(input));
        verify(risk).detect(new Detection(eventId, pair, Instant.parse("2025-03-01T00:00:00Z"), 5));
    }

    @Test void rejectsInvalidEnvelopeAndPayloadBeforeTouchingState() {
        List<Consumer<ObjectNode>> changes = List.of(
                e -> e.put("eventType", "analytics.other"),
                e -> e.put("producer", "contract-service"),
                e -> e.put("eventVersion", 2),
                e -> e.put("eventId", "1-1-1-1-1"),
                e -> e.put("unexpected", true),
                e -> e.put("occurredAt", 1234),
                e -> payload(e).put("buyerId", "not-a-uuid"),
                e -> payload(e).put("buyerOrganizationId", "invalid"),
                e -> payload(e).put("sellerOrganizationId", 42),
                e -> payload(e).putArray("contractIds").add(123),
                e -> payload(e).put("nearThresholdCount", 0),
                e -> payload(e).put("nearThresholdCount", "5"),
                e -> payload(e).put("nearThresholdCount", 5.1),
                e -> payload(e).remove("windowStart"),
                e -> payload(e).put("windowEnd", "2025-03-01"),
                e -> payload(e).put("detectedAt", "2025-03-01T00:00Z"),
                e -> payload(e).put("unexpected", true));
        for (var change : changes) {
            var input = event();
            change.accept(input);
            assertThatThrownBy(() -> consumer.accept(ReputationFactConsumerTest.message(input)))
                    .hasMessage("Invalid structuring detection event")
                    .isInstanceOf(AmqpRejectAndDontRequeueException.class);
        }
        verifyNoInteractions(risk);
    }

    @Test void storageFailureEscapesForContainerRetry() {
        var failure = new DataAccessResourceFailureException("database unavailable");
        doThrow(failure).when(risk).detect(any());
        assertThatThrownBy(() -> consumer.accept(ReputationFactConsumerTest.message(event()))).isSameAs(failure);
    }

    private ObjectNode event() {
        var input = new ObjectMapper().createObjectNode();
        input.put("eventId", eventId.toString());
        input.put("eventType", "analytics.structuring_pattern_detected");
        input.put("eventVersion", 1);
        input.put("producer", "analytics-service");
        input.put("occurredAt", "2025-03-02T00:00:00Z");
        input.put("aggregateId", UUID.randomUUID().toString());
        var payload = input.putObject("payload");
        payload.put("buyerId", pair.buyerId().toString());
        payload.put("sellerId", pair.sellerId().toString());
        var contracts = payload.putArray("contractIds");
        for (int i = 0; i < 5; i++) contracts.add(UUID.randomUUID().toString());
        payload.put("nearThresholdCount", 5);
        payload.put("windowStart", "2024-12-01T00:00:00Z");
        payload.put("windowEnd", "2025-03-01T00:00:00Z");
        payload.put("detectedAt", "2025-03-01T07:00:00+07:00");
        return input;
    }

    private static ObjectNode payload(ObjectNode event) {
        return (ObjectNode) event.get("payload");
    }
}
