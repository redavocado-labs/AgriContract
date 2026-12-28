package com.agricontract.reputation.infrastructure.messaging;

import com.agricontract.eventing.EventEnvelopeCodec;
import com.agricontract.reputation.application.dto.ProcessLockoutCommand;
import com.agricontract.reputation.application.exception.ImmutableFactConflictException;
import com.agricontract.reputation.application.usecase.ProcessRemedyDelivery;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class RemedyFinalizedConsumerTest {
    private final ProcessRemedyDelivery delivery = mock(ProcessRemedyDelivery.class);
    private final RemedyFinalizedConsumer consumer = new RemedyFinalizedConsumer(new EventEnvelopeCodec(), delivery);

    private ObjectNode event() throws Exception {
        return (ObjectNode) new ObjectMapper().readTree("""
                {"eventId":"%s","eventType":"remedy.finalized","eventVersion":1,
                 "occurredAt":"2026-12-01T00:00:00Z","producer":"contract-service","aggregateId":"%s",
                 "correlationId":"correlation","payload":{"remedyDecisionId":"%s","attributionDecisionId":"%s",
                 "breachCaseId":null,"contractId":"%s","buyerId":"%s","sellerId":"%s",
                 "affectedMilestoneIds":[],"settledMilestoneCount":0,"finalBreachingRole":"BUYER",
                 "breachReasonCode":"LATE_PAYMENT","qualityDisposition":null,"decisionSource":"SYSTEM",
                 "penaltyEligible":false,"reputationEligible":true,"remedyLegs":[]}}
                """.formatted(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID()));
    }
    private Message message(ObjectNode event) { return new Message(event.toString().getBytes(StandardCharsets.UTF_8)); }

    @Test void deliveryMetadataChangesOnlyDeliveryFingerprint() throws Exception {
        var event = event();
        consumer.accept(message(event));
        var next = event.deepCopy().put("eventId", UUID.randomUUID().toString()).put("correlationId", "next");
        consumer.accept(message(next));
        var command = ArgumentCaptor.forClass(ProcessLockoutCommand.class);
        var fingerprint = ArgumentCaptor.forClass(String.class);
        var decision = ArgumentCaptor.forClass(String.class);
        verify(delivery, times(2)).execute(command.capture(), fingerprint.capture(), decision.capture());
        assertThat(command.getAllValues().getFirst().sourceEventId()).isEqualTo(UUID.fromString(event.path("eventId").asText()));
        assertThat(command.getAllValues().getLast().correlationId()).isEqualTo("next");
        assertThat(fingerprint.getAllValues()).doesNotHaveDuplicates().allMatch(value -> value.matches("[0-9a-f]{64}"));
        assertThat(decision.getAllValues().getFirst()).isEqualTo(decision.getAllValues().getLast()).matches("[0-9a-f]{64}");
    }

    @Test void acceptsOptionalOrganizationsWithoutChangingDecisionEvidence() throws Exception {
        var legacy = event();
        consumer.accept(message(legacy));
        var extended = legacy.deepCopy().put("eventId", UUID.randomUUID().toString());
        ((ObjectNode) extended.get("payload")).putNull("buyerOrganizationId").put("sellerOrganizationId", UUID.randomUUID().toString());
        consumer.accept(message(extended));
        var decision = ArgumentCaptor.forClass(String.class);
        verify(delivery, times(2)).execute(any(), anyString(), decision.capture());
        assertThat(decision.getAllValues().getFirst()).isEqualTo(decision.getAllValues().getLast());
    }
    @Test void rejectsInvalidOrganizationsAndUnknownFields() throws Exception {
        for (String field : new String[]{"buyerOrganizationId", "sellerOrganizationId", "unknown"}) {
            var input = event();
            ((ObjectNode) input.get("payload")).put(field, "invalid");
            assertThatThrownBy(() -> consumer.accept(message(input))).isInstanceOf(AmqpRejectAndDontRequeueException.class);
        }
        verifyNoInteractions(delivery);
    }

    @Test void malformedPayloadIsRejectedBeforeApplicationWork() throws Exception {
        var event = event();
        ((ObjectNode) event.path("payload")).put("settledMilestoneCount", "0");
        assertThatThrownBy(() -> consumer.accept(message(event))).isInstanceOf(AmqpRejectAndDontRequeueException.class);
        verifyNoInteractions(delivery);
    }

    @Test void conflictingFactsArePermanentAndDependencyFailuresRemainRetryable() throws Exception {
        var event = event();
        doThrow(new ImmutableFactConflictException()).when(delivery).execute(any(), anyString(), anyString());
        assertThatThrownBy(() -> consumer.accept(message(event))).isInstanceOf(AmqpRejectAndDontRequeueException.class).hasNoCause();
        doThrow(new IllegalStateException("database unavailable")).when(delivery).execute(any(), anyString(), anyString());
        assertThatThrownBy(() -> consumer.accept(message(event))).isInstanceOf(IllegalStateException.class).hasMessage("database unavailable");
    }
}
