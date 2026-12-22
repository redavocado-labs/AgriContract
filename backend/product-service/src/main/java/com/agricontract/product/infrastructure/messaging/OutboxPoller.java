package com.agricontract.product.infrastructure.messaging;

import com.agricontract.product.infrastructure.persistence.entity.ProductDomainEventJpaEntity;
import com.agricontract.product.infrastructure.persistence.repository.ProductDomainEventJpaRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static com.agricontract.product.infrastructure.persistence.entity.ProductDomainEventJpaEntity.Status.FAILED;
import static com.agricontract.product.infrastructure.persistence.entity.ProductDomainEventJpaEntity.Status.PUBLISHED;

/**
 * Publishes product_domain_events on agricontract.events with the event type as routing key, in the wire format the
 * consumers already read (the stored JSON through the service's JSON converter). #987, the same guarantees as the shared
 * java-eventing poller:
 * <ul>
 *   <li>one batch per poll, locked with {@code FOR UPDATE SKIP LOCKED}, so two replicas never publish the same row;</li>
 *   <li>a row is PUBLISHED only after the broker confirmed it and did not return it (mandatory), so an unroutable or
 *   dropped message stays PENDING instead of being lost;</li>
 *   <li>the batch stops at the first publish failure: later rows are not sent ahead of it, and a stalled broker costs one
 *   confirm timeout per poll.</li>
 * </ul>
 * A row whose stored JSON cannot be read never becomes publishable, so it is set FAILED and the batch goes on.
 */
@Component
@Slf4j
public class OutboxPoller {
    static final String EXCHANGE = "agricontract.events";

    private final ProductDomainEventJpaRepository repository;
    private final RabbitTemplate rabbitTemplate;
    private final TransactionTemplate transactionTemplate;
    private final ObjectMapper objectMapper;
    private final int batchSize;
    private final Duration confirmTimeout;

    @Autowired
    public OutboxPoller(ProductDomainEventJpaRepository repository, ConnectionFactory connectionFactory,
                        MessageConverter jsonMessageConverter, PlatformTransactionManager transactionManager,
                        ObjectMapper objectMapper,
                        @Value("${product.outbox.batch-size:50}") int batchSize,
                        @Value("${product.outbox.confirm-timeout:PT5S}") Duration confirmTimeout) {
        this(repository, mandatoryTemplate(connectionFactory, jsonMessageConverter),
                new TransactionTemplate(transactionManager), objectMapper, batchSize, confirmTimeout);
    }

    OutboxPoller(ProductDomainEventJpaRepository repository, RabbitTemplate rabbitTemplate,
                 TransactionTemplate transactionTemplate, ObjectMapper objectMapper, int batchSize,
                 Duration confirmTimeout) {
        if (batchSize < 1) {
            throw new IllegalArgumentException("product.outbox.batch-size must be at least 1");
        }
        this.repository = repository;
        this.rabbitTemplate = rabbitTemplate;
        this.transactionTemplate = transactionTemplate;
        this.objectMapper = objectMapper;
        this.batchSize = batchSize;
        this.confirmTimeout = confirmTimeout;
    }

    // A private template, so mandatory=true does not change how the service's own RabbitTemplate behaves.
    private static RabbitTemplate mandatoryTemplate(ConnectionFactory connectionFactory, MessageConverter converter) {
        // Without confirms and returns the poller cannot tell a delivered event from a dropped one.
        if (!connectionFactory.isPublisherConfirms() || !connectionFactory.isPublisherReturns()) {
            throw new IllegalStateException("Outbox poller requires spring.rabbitmq.publisher-confirm-type=correlated"
                    + " and spring.rabbitmq.publisher-returns=true");
        }
        RabbitTemplate template = new RabbitTemplate(connectionFactory);
        template.setMessageConverter(converter);
        template.setMandatory(true);
        // Returns reach the poller through CorrelationData.getReturned(); this only stops the template from warning
        // "no callback available" on every unroutable publish.
        template.setReturnsCallback(returned -> { });
        return template;
    }

    @Scheduled(fixedDelayString = "${product.outbox.poll-interval:PT1S}")
    public void publishPendingEvents() {
        transactionTemplate.executeWithoutResult(status -> {
            for (ProductDomainEventJpaEntity row : repository.lockPendingBatch(batchSize)) {
                Map<String, Object> payload;
                try {
                    payload = objectMapper.readValue(row.getPayload(), new TypeReference<>() {});
                } catch (JsonProcessingException e) {
                    log.error("Outbox event {} ({}) has unreadable JSON, set FAILED: {}", row.getEventId(),
                            row.getEventType(), e.getOriginalMessage());
                    row.setStatus(FAILED);
                    continue;
                }
                try {
                    publish(row, payload);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                } catch (Exception e) {
                    log.warn("Failed to publish outbox event {} ({}) to {}, stopping this batch, will retry next poll: {}",
                            row.getEventId(), row.getEventType(), EXCHANGE,
                            e.getMessage() != null ? e.getMessage() : e.getClass().getSimpleName());
                    return;
                }
                // managed entity: written on commit, together with the rest of the batch
                row.setStatus(PUBLISHED);
                row.setPublishedAt(LocalDateTime.now());
                log.debug("Published event {} ({}) to {}", row.getEventId(), row.getEventType(), EXCHANGE);
            }
        });
    }

    private void publish(ProductDomainEventJpaEntity row, Map<String, Object> payload) throws Exception {
        CorrelationData cd = new CorrelationData(row.getEventId());
        rabbitTemplate.convertAndSend(EXCHANGE, row.getEventType(), payload, cd);

        CorrelationData.Confirm confirm;
        try {
            confirm = cd.getFuture().get(confirmTimeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            throw new IllegalStateException("No publisher confirm within " + confirmTimeout);
        }
        if (!confirm.isAck()) {
            throw new IllegalStateException("Broker nacked publish"
                    + (confirm.getReason() != null ? ": " + confirm.getReason() : ""));
        }
        if (cd.getReturned() != null) {
            throw new IllegalStateException("Unroutable: no queue bound for routing key " + row.getEventType());
        }
    }
}
