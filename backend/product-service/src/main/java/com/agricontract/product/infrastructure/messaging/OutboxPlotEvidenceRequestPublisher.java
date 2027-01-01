package com.agricontract.product.infrastructure.messaging;

import com.agricontract.eventing.correlation.CorrelationIds;
import com.agricontract.product.application.port.PlotEvidenceRequestPublisher;
import com.agricontract.product.domain.model.PlotRegistryEntry;
import com.agricontract.product.domain.model.PlotReview;
import com.agricontract.product.domain.model.vo.PlotReviewDecision;
import com.agricontract.product.infrastructure.persistence.entity.ProductDomainEventJpaEntity;
import com.agricontract.product.infrastructure.persistence.repository.ProductDomainEventJpaRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * notification.plot_evidence_requested in the commandEnvelope of notification-commands.yaml. The row goes to this
 * service's outbox, whose poller publishes the stored JSON as-is on agricontract.events with the event type as routing
 * key, where notification-service binds the command (#727). correlationId is the one of the OPERATOR's request, or
 * the command's eventId outside one (D185); there is no causationId. Times come from the stored decision, not the
 * clock.
 */
@Component
@RequiredArgsConstructor
public class OutboxPlotEvidenceRequestPublisher implements PlotEvidenceRequestPublisher {

    static final String EVENT_TYPE = "notification.plot_evidence_requested";
    static final String PRODUCER = "product-service";

    private final ProductDomainEventJpaRepository outbox;
    private final ObjectMapper objectMapper;

    @Override
    public void evidenceRequested(PlotReview review, PlotRegistryEntry plot, String recipientEmail,
                                  PlotReviewDecision decision) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("registryEntryId", plot.getRegistryEntryId().value());
        payload.put("householdLabel", plot.getHouseholdLabel());
        payload.put("userId", plot.getSellerId());
        payload.put("recipientEmail", recipientEmail);
        payload.put("reasons", review.getReasons().stream().sorted().map(Enum::name).toList());
        payload.put("operatorNote", decision.note());
        payload.put("requestedAt", decision.decidedAt().toString());

        String eventId = UUID.randomUUID().toString();
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("eventId", eventId);
        envelope.put("eventType", EVENT_TYPE);
        envelope.put("eventVersion", 1);
        envelope.put("occurredAt", decision.decidedAt().toString());
        envelope.put("producer", PRODUCER);
        envelope.put("aggregateId", plot.getRegistryEntryId().value());
        envelope.put("correlationId", CorrelationIds.current().orElse(eventId));
        envelope.put("causationId", null);
        envelope.put("payload", payload);

        try {
            outbox.save(ProductDomainEventJpaEntity.builder()
                    .eventId(eventId)
                    .eventType(EVENT_TYPE)
                    .aggregateId(plot.getRegistryEntryId().value())
                    .payload(objectMapper.writeValueAsString(envelope))
                    .status(ProductDomainEventJpaEntity.Status.PENDING)
                    .build());
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize " + EVENT_TYPE, e);
        }
    }
}
