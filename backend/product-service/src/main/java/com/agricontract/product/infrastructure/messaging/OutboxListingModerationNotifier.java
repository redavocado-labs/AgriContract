package com.agricontract.product.infrastructure.messaging;

import com.agricontract.eventing.correlation.CorrelationIds;
import com.agricontract.product.application.port.ListingModerationNotifier;
import com.agricontract.product.domain.model.Listing;
import com.agricontract.product.domain.model.vo.ListingModerationAction;
import com.agricontract.product.infrastructure.persistence.entity.ProductDomainEventJpaEntity;
import com.agricontract.product.infrastructure.persistence.repository.ProductDomainEventJpaRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * notification.listing_moderation_requested in the commandEnvelope of notification-commands.yaml, through this
 * service's outbox like {@link OutboxPlotEvidenceRequestPublisher}. correlationId is the one of the OPERATOR's
 * request, or the command's eventId outside one (D185); there is no causationId.
 */
@Component
@RequiredArgsConstructor
public class OutboxListingModerationNotifier implements ListingModerationNotifier {

    static final String EVENT_TYPE = "notification.listing_moderation_requested";
    static final String PRODUCER = "product-service";

    private final ProductDomainEventJpaRepository outbox;
    private final ObjectMapper objectMapper;

    @Override
    public void moderated(Listing listing, String recipientEmail, ListingModerationAction action, String reason,
                          Instant occurredAt) {
        String listingId = listing.getListingId().value();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("listingId", listingId);
        payload.put("productName", listing.getProductName());
        payload.put("userId", listing.getSellerId());
        payload.put("recipientEmail", recipientEmail);
        payload.put("action", action == ListingModerationAction.SUSPEND ? "SUSPENDED" : "UNSUSPENDED");
        payload.put("reason", reason);
        payload.put("occurredAt", occurredAt.toString());

        String eventId = UUID.randomUUID().toString();
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("eventId", eventId);
        envelope.put("eventType", EVENT_TYPE);
        envelope.put("eventVersion", 1);
        envelope.put("occurredAt", occurredAt.toString());
        envelope.put("producer", PRODUCER);
        envelope.put("aggregateId", listingId);
        envelope.put("correlationId", CorrelationIds.current().orElse(eventId));
        envelope.put("causationId", null);
        envelope.put("payload", payload);

        try {
            outbox.save(ProductDomainEventJpaEntity.builder()
                    .eventId(eventId)
                    .eventType(EVENT_TYPE)
                    .aggregateId(listingId)
                    .payload(objectMapper.writeValueAsString(envelope))
                    .status(ProductDomainEventJpaEntity.Status.PENDING)
                    .build());
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize " + EVENT_TYPE, e);
        }
    }
}
