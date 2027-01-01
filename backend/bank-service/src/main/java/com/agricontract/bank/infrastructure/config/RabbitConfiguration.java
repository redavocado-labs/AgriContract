package com.agricontract.bank.infrastructure.config;

import com.agricontract.bank.infrastructure.messaging.DlqMonitor;
import com.agricontract.bank.infrastructure.messaging.InvalidEventPayloadException;
import com.agricontract.eventing.deadletter.DeadLetterQueues;
import com.agricontract.eventing.deadletter.DeadLetters;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarable;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.config.RetryInterceptorBuilder;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.amqp.SimpleRabbitListenerContainerFactoryConfigurer;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.retry.policy.SimpleRetryPolicy;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Commands arrive on escrow's exchange; results leave on bank's own exchange (published by the java-eventing outbox
 * poller, agricontract.eventing.outbox.exchange). bank-service has its own DLX, as every new consumer must.
 */
@Configuration
@EnableScheduling
public class RabbitConfiguration {

    public static final String ESCROW_EXCHANGE = "agricontract.escrow";
    public static final String ANALYTICS_EXCHANGE = "agricontract.analytics";
    public static final String BANK_EXCHANGE = "agricontract.bank";
    public static final String DLX = "agricontract.bank.dlx";
    public static final String LOCK_REQUEST_KEY = "bank.lock_requested";
    public static final String LOCK_REQUEST_QUEUE = "bank-svc." + LOCK_REQUEST_KEY;
    public static final String LOCK_REQUEST_DLQ = LOCK_REQUEST_QUEUE + ".dlq";
    public static final String RELEASE_REQUEST_KEY = "bank.release_requested";
    public static final String RELEASE_REQUEST_QUEUE = "bank-svc." + RELEASE_REQUEST_KEY;
    public static final String REFUND_REQUEST_KEY = "bank.refund_requested";
    public static final String REFUND_REQUEST_QUEUE = "bank-svc." + REFUND_REQUEST_KEY;
    public static final String SEIZE_REQUEST_KEY = "bank.seize_requested";
    public static final String SEIZE_REQUEST_QUEUE = "bank-svc." + SEIZE_REQUEST_KEY;
    public static final String STRUCTURING_PATTERN_KEY = "analytics.structuring_pattern_detected";
    public static final String STRUCTURING_PATTERN_QUEUE = "bank-svc." + STRUCTURING_PATTERN_KEY;
    public static final String STRUCTURING_PATTERN_DLQ = STRUCTURING_PATTERN_QUEUE + ".dlq";
    /** Consumed by the shared listener to cancel the replay proposals of a locked staff member (#258). */
    public static final String STAFF_QUEUE = "bank-svc." + DeadLetterQueues.STAFF_ACCOUNT_CHANGED;
    static final List<String> QUEUES = List.of(LOCK_REQUEST_QUEUE, RELEASE_REQUEST_QUEUE, REFUND_REQUEST_QUEUE,
            SEIZE_REQUEST_QUEUE, STRUCTURING_PATTERN_QUEUE, STAFF_QUEUE);
    public static final List<String> DLQS = QUEUES.stream().map(queue -> queue + ".dlq").toList();

    @Bean
    Declarables bankTopology() {
        TopicExchange escrow = new TopicExchange(ESCROW_EXCHANGE, true, false);
        TopicExchange analytics = new TopicExchange(ANALYTICS_EXCHANGE, true, false);
        TopicExchange bank = new TopicExchange(BANK_EXCHANGE, true, false);
        TopicExchange user = new TopicExchange("agricontract.user", true, false);
        DirectExchange dlx = new DirectExchange(DLX, true, false);
        List<Declarable> declarables = new ArrayList<>(List.of(escrow, analytics, bank, user, dlx));
        commandQueue(declarables, LOCK_REQUEST_QUEUE, LOCK_REQUEST_KEY, escrow, dlx);
        commandQueue(declarables, RELEASE_REQUEST_QUEUE, RELEASE_REQUEST_KEY, escrow, dlx);
        commandQueue(declarables, REFUND_REQUEST_QUEUE, REFUND_REQUEST_KEY, escrow, dlx);
        commandQueue(declarables, SEIZE_REQUEST_QUEUE, SEIZE_REQUEST_KEY, escrow, dlx);
        commandQueue(declarables, STRUCTURING_PATTERN_QUEUE, STRUCTURING_PATTERN_KEY, analytics, dlx);
        commandQueue(declarables, STAFF_QUEUE, DeadLetterQueues.STAFF_ACCOUNT_CHANGED, user, dlx);
        return new Declarables(declarables);
    }

    /** Every queue is about money, suspicious trades or staff accounts: every replay needs an ADMIN (design 8b.1). */
    @Bean
    DeadLetterQueues deadLetterQueues() {
        return new DeadLetterQueues("bank", QUEUES, Set.copyOf(QUEUES), STAFF_QUEUE);
    }

    private static void commandQueue(List<Declarable> declarables, String queueName, String routingKey,
                                     TopicExchange source, DirectExchange dlx) {
        Queue queue = QueueBuilder.durable(queueName).deadLetterExchange(DLX).build();
        Queue dlq = QueueBuilder.durable(queueName + ".dlq").build();
        declarables.add(queue);
        declarables.add(dlq);
        declarables.add(BindingBuilder.bind(queue).to(source).with(routingKey));
        // Dead-lettered messages keep their original routing key.
        declarables.add(BindingBuilder.bind(dlq).to(dlx).with(routingKey));
        // A replayed message (#258) carries its queue's own name: it would be lost if it failed again.
        declarables.add(BindingBuilder.bind(dlq).to(dlx).with(queueName));
    }

    @Bean
    SimpleRabbitListenerContainerFactory rabbitListenerContainerFactory(
            SimpleRabbitListenerContainerFactoryConfigurer configurer, ConnectionFactory connectionFactory) {
        SimpleRabbitListenerContainerFactory factory = new SimpleRabbitListenerContainerFactory();
        configurer.configure(factory, connectionFactory);
        factory.setDefaultRequeueRejected(false);
        // A broken payload fails the same way every time: straight to the DLQ. Other failures (database down) get
        // three attempts first.
        SimpleRetryPolicy retryPolicy = new SimpleRetryPolicy(3,
                Map.of(InvalidEventPayloadException.class, false, AmqpRejectAndDontRequeueException.class, false),
                true, true);
        factory.setAdviceChain(RetryInterceptorBuilder.stateless()
                .retryPolicy(retryPolicy)
                .backOffOptions(1000, 2, 4000)
                .recoverer((message, cause) -> {
                    // The default recoverer logs the whole message, payload included.
                    throw new AmqpRejectAndDontRequeueException("bank command rejected to the DLQ", cause);
                })
                .build());
        return factory;
    }

    @Bean
    @ConditionalOnProperty(name = "bank.dlq-monitor.enabled", havingValue = "true", matchIfMissing = true)
    DlqMonitor bankDlqMonitor(CachingConnectionFactory connectionFactory, DeadLetters deadLetters,
                              @Value("${bank.dlq-monitor.timeout-ms:3000}") int timeoutMillis) {
        return new DlqMonitor(connectionFactory.getRabbitConnectionFactory(), DLQS, timeoutMillis,
                deadLetters::countWaiting);
    }
}
