package com.agricontract.product.infrastructure.messaging;

import com.agricontract.eventing.EventEnvelope;
import com.agricontract.eventing.EventEnvelopeCodec;
import com.agricontract.eventing.InvalidEnvelopeException;
import com.agricontract.eventing.inbox.ProcessedEventStore;
import com.agricontract.product.application.exception.InvalidEventPayloadException;
import com.agricontract.product.application.dto.ContractCreatedCommand;
import com.agricontract.product.application.usecase.ConfirmContractCreatedUseCase;
import com.agricontract.product.infrastructure.config.RabbitMQConfig;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.Set;

import static com.agricontract.product.infrastructure.messaging.ContractEventPayloads.quantity;
import static com.agricontract.product.infrastructure.messaging.ContractEventPayloads.text;
import static com.agricontract.product.infrastructure.messaging.ContractEventPayloads.uuidText;

/**
 * Consumes contract.created (contracts/events/golden-flow-events.yaml#contractCreated). The envelope is validated by
 * the shared EventEnvelopeCodec; only the contract.created payload is checked here. A malformed event is rejected
 * straight to the DLQ (not retried, see RabbitMQConfig); processing failures are retried, then dead-lettered.
 * The eventId claim and the use case commit in one transaction: a redelivery is skipped, a failure leaves no claim.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ContractCreatedConsumer {

    // stored in processed_event (V22 backfills it): renaming it would process old events again
    static final String CONSUMER_NAME = "product-service.contract-created";

    // the frozen payload is closed (additionalProperties: false)
    private static final Set<String> PAYLOAD_FIELDS = Set.of("contractId", "listingId", "reservedQuantity", "createdAt");

    private final EventEnvelopeCodec codec;
    private final ProcessedEventStore processedEvents;
    private final ConfirmContractCreatedUseCase confirmContractCreatedUseCase;
    private final TransactionTemplate transactionTemplate;

    @RabbitListener(queues = RabbitMQConfig.CONTRACT_CREATED_QUEUE)
    public void onContractCreated(Message message) {
        EventEnvelope event = parse(message);
        ContractCreatedCommand command = toCommand(event);
        transactionTemplate.executeWithoutResult(status -> {
            if (!processedEvents.markProcessed(CONSUMER_NAME, event)) {
                log.debug("Skipping duplicate contract.created {} for contract {}", command.eventId(),
                        command.contractId());
                return;
            }
            confirmContractCreatedUseCase.execute(command);
        });
    }

    private EventEnvelope parse(Message message) {
        try {
            return codec.parse(message.getBody());
        } catch (InvalidEnvelopeException | IllegalArgumentException e) {
            throw rejected(e);
        }
    }

    private ContractCreatedCommand toCommand(EventEnvelope event) {
        try {
            if (!"contract.created".equals(event.eventType())
                    || !"contract-service".equals(event.producer())
                    || event.eventVersion() != 1) {
                throw new IllegalArgumentException("Unexpected event type, producer or version");
            }
            Map<String, Object> payload = event.payload();
            if (payload == null) {
                throw new IllegalArgumentException("Missing payload");
            }
            if (!PAYLOAD_FIELDS.containsAll(payload.keySet())) {
                throw new IllegalArgumentException("Unknown payload field");
            }
            BigDecimal reservedQuantity = quantity(payload.get("reservedQuantity"));
            OffsetDateTime.parse(text(payload, "createdAt"));
            return new ContractCreatedCommand(
                    event.eventId(),
                    uuidText(payload, "contractId"),
                    uuidText(payload, "listingId"),
                    reservedQuantity);
        } catch (IllegalArgumentException | DateTimeException e) {
            throw rejected(e);
        }
    }

    private static InvalidEventPayloadException rejected(RuntimeException e) {
        log.error("event=contract_created_rejected alert=OPERATOR reason={}", e.getMessage());
        return new InvalidEventPayloadException("Invalid contract.created event", e);
    }
}
