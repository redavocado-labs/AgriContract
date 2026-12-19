package com.agricontract.rfq.infrastructure.messaging;

import com.agricontract.eventing.EventEnvelope;
import com.agricontract.eventing.outbox.OutboxWriter;
import com.agricontract.rfq.application.dto.Introduction;
import com.agricontract.rfq.application.port.RfqEventPublisher;
import com.agricontract.rfq.domain.model.Rfq;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * rfq.listing_introduced, rfq.updated and rfq.closed (golden-flow-events.yaml), written to event_outbox in the
 * caller's transaction; the java-eventing poller publishes them on agricontract.rfq with the event type as routing key.
 */
@Component
public class OutboxRfqEventPublisher implements RfqEventPublisher {

    static final String PRODUCER = "rfq-service";

    private final OutboxWriter outbox;
    private final Clock clock;

    public OutboxRfqEventPublisher(OutboxWriter outbox, Clock clock) {
        this.outbox = outbox;
        this.clock = clock;
    }

    @Override
    public void listingIntroduced(Introduction i, String correlationId) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("introductionId", i.introductionId().toString());
        payload.put("rfqId", i.rfqId().toString());
        payload.put("rfqVersion", i.rfqVersion());
        payload.put("buyerOrganizationId", i.buyerOrganizationId().toString());
        payload.put("sellerOrganizationId", i.sellerOrganizationId().toString());
        payload.put("listingId", i.listingId().toString());
        payload.put("score", i.score());
        payload.put("occurredAt", i.occurredAt().toString());
        append("rfq.listing_introduced", i.rfqId(), i.occurredAt(), correlationId, payload);
    }

    @Override
    public void updated(Rfq rfq, String correlationId) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("rfqId", rfq.rfqId().toString());
        payload.put("rfqVersion", rfq.version());
        payload.put("buyerOrganizationId", rfq.buyerOrganizationId().toString());
        payload.put("updatedAt", rfq.updatedAt().toString());
        append("rfq.updated", rfq.rfqId(), rfq.updatedAt(), correlationId, payload);
    }

    @Override
    public void closed(Rfq rfq, String correlationId) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("rfqId", rfq.rfqId().toString());
        payload.put("buyerOrganizationId", rfq.buyerOrganizationId().toString());
        payload.put("closedAt", rfq.closedAt().toString());
        append("rfq.closed", rfq.rfqId(), rfq.closedAt(), correlationId, payload);
    }

    private void append(String type, UUID rfqId, Instant occurredAt, String correlationId, Map<String, Object> payload) {
        String correlation = correlationId == null || correlationId.isBlank()
                ? UUID.randomUUID().toString() : correlationId;
        outbox.append(new EventEnvelope(UUID.randomUUID(), type, 1, occurredAt != null ? occurredAt : clock.instant(),
                PRODUCER, rfqId.toString(), correlation, null, null, payload));
    }
}
