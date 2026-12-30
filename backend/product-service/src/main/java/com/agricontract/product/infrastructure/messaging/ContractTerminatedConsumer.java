package com.agricontract.product.infrastructure.messaging;

import com.agricontract.eventing.EventEnvelope;
import com.agricontract.eventing.EventEnvelopeCodec;
import com.agricontract.eventing.InvalidEnvelopeException;
import com.agricontract.eventing.inbox.ProcessedEventStore;
import com.agricontract.product.application.dto.ContractTerminatedCommand;
import com.agricontract.product.application.exception.InvalidEventPayloadException;
import com.agricontract.product.application.usecase.ApplyContractTerminatedUseCase;
import com.agricontract.product.domain.model.vo.TerminationType;
import com.agricontract.product.infrastructure.config.RabbitMQConfig;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.Map;
import java.util.Set;

import static com.agricontract.product.infrastructure.messaging.ContractEventPayloads.quantity;
import static com.agricontract.product.infrastructure.messaging.ContractEventPayloads.text;
import static com.agricontract.product.infrastructure.messaging.ContractEventPayloads.uuidText;

/**
 * Consumes contract.terminated (contracts/events/golden-flow-events.yaml#contractTerminated). An event without
 * undeliveredQuantity is accepted: those published before #1154 can still be in a queue. A malformed event goes
 * straight to the DLQ; processing failures are retried, then dead-lettered. The eventId claim and the use case commit in
 * one transaction.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ContractTerminatedConsumer {

    // stored in processed_event: renaming it would process old events again
    static final String CONSUMER_NAME = "product-service.contract-terminated";

    private static final String UNDELIVERED_QUANTITY = "undeliveredQuantity";

    // the frozen payload is closed (additionalProperties: false). contract-service sends undeliveredQuantity too; the
    // contract lists it under x-planned-properties until the analytics-service test accepts an optional property
    private static final Set<String> PAYLOAD_FIELDS = Set.of("contractId", "terminationType", "requestedBy",
            "finalBreachingRole", "breachReasonCode", "remedyDecisionId", "breachCaseId", "affectedMilestoneIds",
            "supersededByContractId", "replacesContractId", UNDELIVERED_QUANTITY);

    private final EventEnvelopeCodec codec;
    private final ProcessedEventStore processedEvents;
    private final ApplyContractTerminatedUseCase useCase;
    private final TransactionTemplate transactionTemplate;

    @RabbitListener(queues = RabbitMQConfig.CONTRACT_TERMINATED_QUEUE)
    public void onContractTerminated(Message message) {
        EventEnvelope event = parse(message);
        ContractTerminatedCommand command = toCommand(event);
        transactionTemplate.executeWithoutResult(status -> {
            if (!processedEvents.markProcessed(CONSUMER_NAME, event)) {
                log.debug("Skipping duplicate contract.terminated {} for contract {}", command.eventId(),
                        command.contractId());
                return;
            }
            useCase.execute(command);
        });
    }

    private EventEnvelope parse(Message message) {
        try {
            return codec.parse(message.getBody());
        } catch (InvalidEnvelopeException | IllegalArgumentException e) {
            throw rejected(e);
        }
    }

    private static ContractTerminatedCommand toCommand(EventEnvelope event) {
        try {
            if (!"contract.terminated".equals(event.eventType())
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
            BigDecimal undelivered = payload.get(UNDELIVERED_QUANTITY) == null
                    ? null : quantity(payload, UNDELIVERED_QUANTITY);
            return new ContractTerminatedCommand(
                    event.eventId(),
                    uuidText(payload, "contractId"),
                    terminationType(text(payload, "terminationType")),
                    undelivered);
        } catch (IllegalArgumentException e) {
            throw rejected(e);
        }
    }

    private static TerminationType terminationType(String value) {
        try {
            return TerminationType.valueOf(value);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("Unknown terminationType");
        }
    }

    private static InvalidEventPayloadException rejected(RuntimeException e) {
        log.error("event=contract_terminated_rejected alert=OPERATOR reason={}", e.getMessage());
        return new InvalidEventPayloadException("Invalid contract.terminated event", e);
    }
}
