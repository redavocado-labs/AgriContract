package com.agricontract.eventing.deadletter;

import com.agricontract.eventing.EventEnvelopeCodec;
import com.agricontract.eventing.EventingAutoConfiguration;
import com.agricontract.eventing.inbox.ProcessedEventStore;
import com.agricontract.web.error.ApiException;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.listener.SimpleMessageListenerContainer;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.amqp.RabbitProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;

/**
 * DLQ replay (data-governance design §8b.1), only for a service that declares a {@link DeadLetterQueues} bean named
 * deadLetterQueues (StaffAccountLockListener looks it up by name). The service also copies db/eventing/V2 into its
 * migrations, binds each queue's own name on its DLX to the .dlq, and lets OPERATOR and ADMIN reach
 * /api/v1/admin/dlq/{service} in its security chain.
 *
 * <p>A service that already consumes its staff queue sets {@value #STAFF_LISTENER_PROPERTY}=false, or two listeners
 * would share the events; its own consumer then calls {@link DeadLetters#cancelProposalsOf}.
 */
@AutoConfiguration(after = EventingAutoConfiguration.class)
@ConditionalOnClass({JdbcTemplate.class, RabbitTemplate.class, RestController.class, ApiException.class})
@ConditionalOnBean(DeadLetterQueues.class)
public class DeadLetterAutoConfiguration {

    static final String STAFF_LISTENER_PROPERTY = "agricontract.eventing.dead-letter.staff-listener-enabled";

    private static final Duration CONFIRM_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration STORE_RETRY_DELAY = Duration.ofSeconds(5);

    @Bean
    DeadLetters deadLetters(JdbcTemplate jdbcTemplate, ConnectionFactory connectionFactory,
                            PlatformTransactionManager transactionManager, ProcessedEventStore processedEvents,
                            DeadLetterQueues queues) {
        // Without confirms and returns a replay cannot tell a delivered message from a dropped one.
        if (!connectionFactory.isPublisherConfirms() || !connectionFactory.isPublisherReturns()) {
            throw new IllegalStateException("DLQ replay requires spring.rabbitmq.publisher-confirm-type=correlated"
                    + " and spring.rabbitmq.publisher-returns=true");
        }
        RabbitTemplate rabbitTemplate = new RabbitTemplate(connectionFactory);
        rabbitTemplate.setMandatory(true);
        rabbitTemplate.setReturnsCallback(returned -> { }); // read through CorrelationData.getReturned()
        return new DeadLetters(new DeadLetterStore(jdbcTemplate, queues),
                new DeadLetterSender(rabbitTemplate, CONFIRM_TIMEOUT), queues, processedEvents,
                new TransactionTemplate(transactionManager));
    }

    @Bean
    DeadLetterController deadLetterController(DeadLetters deadLetters, DeadLetterQueues queues) {
        return new DeadLetterController(deadLetters, queues);
    }

    @Bean
    @ConditionalOnProperty(name = STAFF_LISTENER_PROPERTY, havingValue = "true", matchIfMissing = true)
    StaffAccountLockListener staffAccountLockListener(EventEnvelopeCodec codec, DeadLetters deadLetters) {
        return new StaffAccountLockListener(codec, deadLetters);
    }

    /**
     * Its own container, not the service's listener factory: that one rejects without requeue, which on a DLQ would
     * lose the message. One message at a time, so a long DLQ does not take the connection pool from the service.
     */
    @Bean
    SimpleMessageListenerContainer deadLetterIntakeContainer(ConnectionFactory connectionFactory,
                                                             DeadLetters deadLetters, DeadLetterQueues queues,
                                                             RabbitProperties rabbit) {
        SimpleMessageListenerContainer container = new SimpleMessageListenerContainer(connectionFactory);
        container.setQueueNames(queues.queues().stream().map(queue -> queue + DeadMessage.DLQ_SUFFIX)
                .toArray(String[]::new));
        container.setConcurrentConsumers(1);
        container.setPrefetchCount(1);
        container.setMissingQueuesFatal(false);
        container.setAutoStartup(rabbit.getListener().getSimple().isAutoStartup());
        container.setMessageListener(new DeadLetterIntake(deadLetters, STORE_RETRY_DELAY));
        return container;
    }
}
