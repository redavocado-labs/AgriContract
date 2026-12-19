package com.agricontract.rfq.infrastructure.messaging;

import com.agricontract.eventing.EventEnvelope;
import com.agricontract.eventing.EventEnvelopeCodec;
import com.agricontract.rfq.application.dto.ContractEvent;
import com.agricontract.rfq.application.usecase.RecordContractEvent;
import com.agricontract.rfq.infrastructure.config.RabbitConfiguration;
import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.amqp.support.AmqpHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.stereotype.Component;

/**
 * contract.created / signed / withdrawn / terminated / activation_failed (design §5). The queue name gives the
 * expected event type, so an event routed to the wrong queue is rejected rather than counted.
 */
@Component
public class ContractEventConsumer {

    private final EventEnvelopeCodec codec;
    private final RecordContractEvent record;

    public ContractEventConsumer(EventEnvelopeCodec codec, RecordContractEvent record) {
        this.codec = codec;
        this.record = record;
    }

    @RabbitListener(queues = {"rfq-svc.contract.created", "rfq-svc.contract.signed", "rfq-svc.contract.withdrawn",
            "rfq-svc.contract.terminated", "rfq-svc.contract.activation_failed"})
    public void accept(Message message, @Header(AmqpHeaders.CONSUMER_QUEUE) String queue) {
        ContractEvent event;
        try {
            String type = queue.substring(RabbitConfiguration.QUEUE_PREFIX.length());
            EventEnvelope envelope = EventPayloads.parse(codec, message.getBody(), type, "contract-service");
            event = event(envelope);
        } catch (InvalidEventPayloadException | IndexOutOfBoundsException e) {
            throw new AmqpRejectAndDontRequeueException("Invalid contract event; inspect the DLQ");
        }
        record.record(event);
    }

    static ContractEvent event(EventEnvelope envelope) {
        Map<String, Object> p = envelope.payload();
        UUID contractId = EventPayloads.uuid(p, "contractId");
        UUID rfqId = "contract.created".equals(envelope.eventType()) ? EventPayloads.nullableUuid(p, "rfqId") : null;
        BigDecimal quantity = "contract.terminated".equals(envelope.eventType()) ? null
                : EventPayloads.positive(p, "reservedQuantity");
        return new ContractEvent(envelope.eventId(), envelope.eventType(), contractId, rfqId, quantity);
    }
}
