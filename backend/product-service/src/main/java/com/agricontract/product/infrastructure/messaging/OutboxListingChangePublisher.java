package com.agricontract.product.infrastructure.messaging;

import com.agricontract.eventing.correlation.CorrelationIds;
import com.agricontract.product.application.port.ListingChangePublisher;
import com.agricontract.product.domain.model.Listing;
import com.agricontract.product.domain.model.vo.CoffeeType;
import com.agricontract.product.domain.model.vo.ListingChangeType;
import com.agricontract.product.infrastructure.persistence.entity.ProductDomainEventJpaEntity;
import com.agricontract.product.infrastructure.persistence.repository.ProductDomainEventJpaRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * listing.changed in the canonical event envelope, through this service's outbox. correlationId is the one of the
 * request or message that changed the listing, or the event's own id outside one (D185); there is no causationId.
 */
@Component
@RequiredArgsConstructor
public class OutboxListingChangePublisher implements ListingChangePublisher {

    public static final String EVENT_TYPE = "listing.changed";
    static final String PRODUCER = "product-service";

    private final ProductDomainEventJpaRepository outbox;
    private final ObjectMapper objectMapper;
    private final Clock clock;

    @Override
    public void changed(Listing listing, ListingChangeType changeType) {
        if (listing.isLegacyQualitySpecMissing()) {
            // the event requires coffeeType, and a listing without one never matches an RFQ
            return;
        }
        store(listing, changeType, listing.getGoods().declaredQualitySpec().type());
    }

    @Override
    public void changedFromType(Listing listing, CoffeeType previousType) {
        store(listing, ListingChangeType.UPDATED, previousType);
    }

    private void store(Listing listing, ListingChangeType changeType, CoffeeType coffeeType) {
        String listingId = listing.getListingId().value();
        String occurredAt = clock.instant().toString();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("listingId", listingId);
        payload.put("listingVersionToken", listing.getVersionToken());
        payload.put("changeType", changeType.name());
        payload.put("coffeeType", coffeeType.name());
        payload.put("occurredAt", occurredAt);

        String eventId = UUID.randomUUID().toString();
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("eventId", eventId);
        envelope.put("eventType", EVENT_TYPE);
        envelope.put("eventVersion", 1);
        envelope.put("occurredAt", occurredAt);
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
