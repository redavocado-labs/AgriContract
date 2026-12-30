package com.agricontract.product.infrastructure.messaging;

import com.agricontract.eventing.EventEnvelopeCodec;
import com.agricontract.eventing.inbox.ProcessedEventStore;
import com.agricontract.product.application.dto.ContractTerminatedCommand;
import com.agricontract.product.application.exception.InvalidEventPayloadException;
import com.agricontract.product.application.usecase.ApplyContractTerminatedUseCase;
import com.agricontract.product.domain.model.vo.TerminationType;
import com.agricontract.product.infrastructure.contract.FrozenSchemas;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static com.agricontract.product.testsupport.ContractEvents.terminatedBody;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ContractTerminatedConsumerTest {

    private static final UUID EVENT_ID = UUID.fromString("5b0d7f8e-2a5c-4e7b-9a43-0c1f6e9d2b11");
    private static final String CONTRACT_ID = "8f14e45f-ceea-467a-9575-6b4a8a0f3c21";

    private final ApplyContractTerminatedUseCase useCase = mock(ApplyContractTerminatedUseCase.class);
    private final ProcessedEventStore processedEvents = mock(ProcessedEventStore.class);
    private final ContractTerminatedConsumer consumer = new ContractTerminatedConsumer(new EventEnvelopeCodec(),
            processedEvents, useCase, new TransactionTemplate(mock(PlatformTransactionManager.class)));

    @BeforeEach
    void firstDelivery() {
        when(processedEvents.markProcessed(eq("product-service.contract-terminated"), any())).thenReturn(true);
    }

    // events published before #1154 have no undeliveredQuantity and can still be in a queue
    @ParameterizedTest
    @EnumSource(TerminationType.class)
    void eventWithoutUndeliveredQuantity_matchesTheFrozenSchema_andIsHandedOver(TerminationType type)
            throws IOException {
        String body = terminatedBody(EVENT_ID, CONTRACT_ID, type.name(), null);
        FrozenSchemas.assertEvent("contractTerminated", new ObjectMapper().readTree(body));

        deliver(body);

        verify(useCase).execute(new ContractTerminatedCommand(EVENT_ID, CONTRACT_ID, type, null));
    }

    @Test
    void undeliveredQuantity_isHandedOverExactly_andNullStaysNull() {
        deliver(terminatedBody(EVENT_ID, CONTRACT_ID, "MUTUAL_TERMINATION", "12.345"));
        deliver(terminatedBody(EVENT_ID, CONTRACT_ID, "MUTUAL_REPLACEMENT", "null"));

        verify(useCase).execute(new ContractTerminatedCommand(EVENT_ID, CONTRACT_ID,
                TerminationType.MUTUAL_TERMINATION, new BigDecimal("12.345")));
        verify(useCase).execute(new ContractTerminatedCommand(EVENT_ID, CONTRACT_ID,
                TerminationType.MUTUAL_REPLACEMENT, null));
    }

    @Test
    void eventAlreadyClaimed_isAckedWithoutTheUseCase() {
        when(processedEvents.markProcessed(any(), any())).thenReturn(false);

        deliver(terminatedBody(EVENT_ID, CONTRACT_ID, "MUTUAL_TERMINATION", "10"));

        verify(useCase, never()).execute(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "-1", "\"40\""})
    void nonPositiveOrNonNumericQuantity_isRejectedToDlq(String quantity) {
        assertRejected(terminatedBody(EVENT_ID, CONTRACT_ID, "MUTUAL_TERMINATION", quantity));
    }

    @Test
    void malformedEvent_isRejectedToDlq() {
        String valid = terminatedBody(EVENT_ID, CONTRACT_ID, "MUTUAL_TERMINATION", "10");
        assertRejected(terminatedBody(EVENT_ID, CONTRACT_ID, "SOMETHING_ELSE", "10"));
        assertRejected(valid.replace("\"requestedBy\"", "\"extra\":1,\"requestedBy\""));
        assertRejected(valid.replace("\"contract.terminated\"", "\"contract.withdrawn\""));
        assertRejected(valid.replace("\"contract-service\"", "\"escrow-service\""));
        assertRejected(valid.replace("\"eventVersion\":1", "\"eventVersion\":2"));
        assertRejected(valid.replace("\"contractId\":\"" + CONTRACT_ID, "\"contractId\":\"contract-1"));
    }

    private void assertRejected(String body) {
        assertThatThrownBy(() -> deliver(body)).isInstanceOf(InvalidEventPayloadException.class);
        verify(useCase, never()).execute(any());
    }

    private void deliver(String body) {
        consumer.onContractTerminated(new Message(body.getBytes(StandardCharsets.UTF_8), new MessageProperties()));
    }
}
