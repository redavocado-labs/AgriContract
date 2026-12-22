package com.agricontract.product.infrastructure.messaging;

import com.agricontract.product.infrastructure.persistence.entity.ProductDomainEventJpaEntity;
import com.agricontract.product.infrastructure.persistence.repository.ProductDomainEventJpaRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.core.ReturnedMessage;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.AmqpConnectException;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import java.net.ConnectException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import static com.agricontract.product.infrastructure.persistence.entity.ProductDomainEventJpaEntity.Status.FAILED;
import static com.agricontract.product.infrastructure.persistence.entity.ProductDomainEventJpaEntity.Status.PENDING;
import static com.agricontract.product.infrastructure.persistence.entity.ProductDomainEventJpaEntity.Status.PUBLISHED;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** #987: batch + lock, a row is PUBLISHED only on a confirm without a return, the batch stops at the first failure. */
@ExtendWith(MockitoExtension.class)
class OutboxPollerTest {

    private static final int BATCH = 10;

    @Mock private ProductDomainEventJpaRepository repository;
    @Mock private RabbitTemplate rabbitTemplate;

    private OutboxPoller poller;
    private final List<String> sentEventIds = new ArrayList<>();

    @BeforeEach
    void setUp() {
        TransactionTemplate tx = mock(TransactionTemplate.class);
        lenient().doAnswer(inv -> {
            Consumer<TransactionStatus> work = inv.getArgument(0);
            work.accept(new SimpleTransactionStatus());
            return null;
        }).when(tx).executeWithoutResult(any());
        poller = new OutboxPoller(repository, rabbitTemplate, tx, new ObjectMapper(), BATCH, Duration.ofMillis(200));
    }

    @Test
    void confirmedRows_arePublished_inTheLockedBatch_withTheStoredPayload() {
        ProductDomainEventJpaEntity first = row("e1", "category.approved", "{\"categoryId\":\"c1\",\"name\":\"Ca phe\"}");
        ProductDomainEventJpaEntity second = row("e2", "category.rejected", "{\"categoryId\":\"c2\"}");
        when(repository.lockPendingBatch(BATCH)).thenReturn(List.of(first, second));
        broker(cd -> cd.getFuture().complete(new CorrelationData.Confirm(true, null)));

        poller.publishPendingEvents();

        assertThat(first.getStatus()).isEqualTo(PUBLISHED);
        assertThat(first.getPublishedAt()).isNotNull();
        assertThat(second.getStatus()).isEqualTo(PUBLISHED);
        assertThat(sentEventIds).containsExactly("e1", "e2");
        ArgumentCaptor<Object> payload = ArgumentCaptor.forClass(Object.class);
        verify(rabbitTemplate).convertAndSend(eq(OutboxPoller.EXCHANGE), eq("category.approved"), payload.capture(),
                any(CorrelationData.class));
        assertThat(payload.getValue()).isEqualTo(Map.of("categoryId", "c1", "name", "Ca phe"));
    }

    @Test
    void nack_keepsTheRowPending_andStopsTheBatch() {
        ProductDomainEventJpaEntity first = row("e1", "category.approved", "{}");
        ProductDomainEventJpaEntity second = row("e2", "category.approved", "{}");
        when(repository.lockPendingBatch(BATCH)).thenReturn(List.of(first, second));
        broker(cd -> cd.getFuture().complete(new CorrelationData.Confirm(false, "nack")));

        poller.publishPendingEvents();

        assertThat(first.getStatus()).isEqualTo(PENDING);
        assertThat(first.getPublishedAt()).isNull();
        assertThat(second.getStatus()).isEqualTo(PENDING);
        assertThat(sentEventIds).containsExactly("e1");
    }

    @Test
    void unroutable_keepsTheRowPending() {
        ProductDomainEventJpaEntity first = row("e1", "category.approved", "{}");
        when(repository.lockPendingBatch(BATCH)).thenReturn(List.of(first));
        broker(cd -> {
            cd.setReturned(new ReturnedMessage(new Message(new byte[0], new MessageProperties()), 312, "NO_ROUTE",
                    OutboxPoller.EXCHANGE, "category.approved"));
            cd.getFuture().complete(new CorrelationData.Confirm(true, null));
        });

        poller.publishPendingEvents();

        assertThat(first.getStatus()).isEqualTo(PENDING);
    }

    @Test
    void noConfirmInTime_keepsTheRowPending() {
        ProductDomainEventJpaEntity first = row("e1", "category.approved", "{}");
        when(repository.lockPendingBatch(BATCH)).thenReturn(List.of(first));
        broker(cd -> { });

        poller.publishPendingEvents();

        assertThat(first.getStatus()).isEqualTo(PENDING);
    }

    @Test
    void brokerDown_keepsTheRowPending() {
        ProductDomainEventJpaEntity first = row("e1", "category.approved", "{}");
        when(repository.lockPendingBatch(BATCH)).thenReturn(List.of(first));
        doAnswer(inv -> { throw new AmqpConnectException(new ConnectException()); })
                .when(rabbitTemplate).convertAndSend(anyString(), anyString(), any(Object.class),
                        any(CorrelationData.class));

        poller.publishPendingEvents();

        assertThat(first.getStatus()).isEqualTo(PENDING);
    }

    @Test
    void unreadableJson_isSetFailed_andTheBatchGoesOn() {
        ProductDomainEventJpaEntity broken = row("e1", "category.approved", "not json");
        ProductDomainEventJpaEntity next = row("e2", "category.approved", "{}");
        when(repository.lockPendingBatch(BATCH)).thenReturn(List.of(broken, next));
        broker(cd -> cd.getFuture().complete(new CorrelationData.Confirm(true, null)));

        poller.publishPendingEvents();

        assertThat(broken.getStatus()).isEqualTo(FAILED);
        assertThat(next.getStatus()).isEqualTo(PUBLISHED);
        assertThat(sentEventIds).containsExactly("e2");
    }

    @Test
    void emptyBatch_sendsNothing() {
        when(repository.lockPendingBatch(BATCH)).thenReturn(List.of());

        poller.publishPendingEvents();

        verify(rabbitTemplate, never()).convertAndSend(anyString(), anyString(), any(Object.class),
                any(CorrelationData.class));
    }

    @Test
    void batchSize_mustBePositive() {
        assertThatThrownBy(() -> new OutboxPoller(repository, rabbitTemplate, mock(TransactionTemplate.class),
                new ObjectMapper(), 0, Duration.ofSeconds(1)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    // The broker's answer to each publish, applied to that publish's CorrelationData.
    private void broker(Consumer<CorrelationData> answer) {
        doAnswer(inv -> {
            CorrelationData cd = inv.getArgument(3);
            sentEventIds.add(cd.getId());
            answer.accept(cd);
            return null;
        }).when(rabbitTemplate).convertAndSend(anyString(), anyString(), any(Object.class), any(CorrelationData.class));
    }

    private static ProductDomainEventJpaEntity row(String eventId, String eventType, String payload) {
        return ProductDomainEventJpaEntity.builder()
                .eventId(eventId).eventType(eventType).aggregateId("agg-" + eventId).payload(payload)
                .status(PENDING).build();
    }
}
