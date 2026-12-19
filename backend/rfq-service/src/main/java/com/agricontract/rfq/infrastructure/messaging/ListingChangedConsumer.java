package com.agricontract.rfq.infrastructure.messaging;

import com.agricontract.eventing.EventEnvelope;
import com.agricontract.eventing.EventEnvelopeCodec;
import com.agricontract.rfq.application.dto.ListingChanged;
import com.agricontract.rfq.application.usecase.HandleListingChanged;
import com.agricontract.rfq.infrastructure.config.RabbitConfiguration;
import java.util.Set;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

/** listing.changed from product-service (thin event; rfq-service re-reads match-candidates). */
@Component
public class ListingChangedConsumer {

    private static final Set<String> COFFEE_TYPES = Set.of("ARABICA", "ROBUSTA");

    private final EventEnvelopeCodec codec;
    private final HandleListingChanged handle;

    public ListingChangedConsumer(EventEnvelopeCodec codec, HandleListingChanged handle) {
        this.codec = codec;
        this.handle = handle;
    }

    @RabbitListener(queues = RabbitConfiguration.LISTING_CHANGED_QUEUE)
    public void accept(Message message) {
        ListingChanged event;
        try {
            EventEnvelope envelope = EventPayloads.parse(codec, message.getBody(), "listing.changed", "product-service");
            event = new ListingChanged(envelope.eventId(), EventPayloads.uuid(envelope.payload(), "listingId"),
                    EventPayloads.oneOf(envelope.payload(), "coffeeType", COFFEE_TYPES), envelope.correlationId());
        } catch (InvalidEventPayloadException e) {
            throw new AmqpRejectAndDontRequeueException("Invalid listing.changed event; inspect the DLQ");
        }
        handle.handle(event);
    }
}
