package com.agricontract.rfq.infrastructure.config;

import com.agricontract.eventing.deadletter.DeadLetterQueues;
import com.agricontract.eventing.deadletter.DeadLetters;
import com.agricontract.rfq.infrastructure.messaging.DlqMonitor;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarable;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.DirectExchange;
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

/**
 * One durable queue per consumed event, rfq-svc.&lt;routingKey&gt;, dead-lettered to agricontract.rfq.dlx and a
 * .dlq per queue. Contract events come from agricontract.contracts; listing.changed from product-service's outbox
 * exchange agricontract.events, user.staff_account_changed from user-service. Each .dlq is also bound with its queue's
 * own name: a replayed message (#1086) carries that as routing key, and would be lost if it failed again.
 * rfq-service's own events go out on agricontract.rfq (D150).
 */
@Configuration
@EnableScheduling
public class RabbitConfiguration {

    public static final String QUEUE_PREFIX = "rfq-svc.";
    public static final String DLX = "agricontract.rfq.dlx";
    public static final String RFQ_EXCHANGE = "agricontract.rfq";
    public static final String CONTRACTS_EXCHANGE = "agricontract.contracts";
    public static final String PRODUCT_EXCHANGE = "agricontract.events";
    public static final String LISTING_CHANGED_QUEUE = QUEUE_PREFIX + "listing.changed";
    public static final List<String> CONTRACT_KEYS = List.of("contract.created", "contract.signed",
            "contract.withdrawn", "contract.terminated", "contract.activation_failed");
    /** Consumed to cancel the replay proposals of a locked staff member (#1086). */
    public static final String STAFF_QUEUE = QUEUE_PREFIX + DeadLetterQueues.STAFF_ACCOUNT_CHANGED;
    static final List<String> QUEUES = Stream.concat(CONTRACT_KEYS.stream().map(key -> QUEUE_PREFIX + key),
            Stream.of(LISTING_CHANGED_QUEUE, STAFF_QUEUE)).toList();
    /** Replay needs an ADMIN (governance design 8b.1): money, and staff accounts as security events. */
    static final Set<String> APPROVAL_QUEUES = Set.of(QUEUE_PREFIX + "contract.terminated", STAFF_QUEUE);
    public static final List<String> DLQS = QUEUES.stream().map(queue -> queue + ".dlq").toList();

    @Bean
    Declarables rfqBindings() {
        var contracts = new TopicExchange(CONTRACTS_EXCHANGE, true, false);
        var product = new TopicExchange(PRODUCT_EXCHANGE, true, false);
        var users = new TopicExchange("agricontract.user", true, false);
        var dlx = new DirectExchange(DLX, true, false);
        List<Declarable> declarations = new ArrayList<>(List.of(contracts, product, users, dlx,
                new TopicExchange(RFQ_EXCHANGE, true, false)));
        for (String key : CONTRACT_KEYS) {
            bind(declarations, contracts, dlx, key);
        }
        bind(declarations, product, dlx, "listing.changed");
        bind(declarations, users, dlx, DeadLetterQueues.STAFF_ACCOUNT_CHANGED);
        return new Declarables(declarations);
    }

    @Bean
    DeadLetterQueues deadLetterQueues() {
        return new DeadLetterQueues("rfq", QUEUES, APPROVAL_QUEUES, STAFF_QUEUE);
    }

    private static void bind(List<Declarable> declarations, TopicExchange source, DirectExchange dlx, String key) {
        var queue = QueueBuilder.durable(QUEUE_PREFIX + key).deadLetterExchange(dlx.getName()).build();
        var dlq = QueueBuilder.durable(queue.getName() + ".dlq").build();
        declarations.addAll(List.of(queue, dlq, BindingBuilder.bind(queue).to(source).with(key),
                BindingBuilder.bind(dlq).to(dlx).with(key),
                BindingBuilder.bind(dlq).to(dlx).with(queue.getName())));
    }

    @Bean
    @ConditionalOnProperty(name = "rfq.dlq-monitor.enabled", havingValue = "true", matchIfMissing = true)
    DlqMonitor rfqDlqMonitor(CachingConnectionFactory connection, DeadLetters deadLetters,
                             @Value("${rfq.dlq-monitor.timeout-ms:3000}") int timeout,
                             @Value("${rfq.dlq-monitor.interval-ms:300000}") long interval) {
        return new DlqMonitor(connection.getRabbitConnectionFactory(), timeout, interval, deadLetters::countWaiting);
    }

    @Bean
    SimpleRabbitListenerContainerFactory rabbitListenerContainerFactory(
            SimpleRabbitListenerContainerFactoryConfigurer configurer, ConnectionFactory connection) {
        var factory = new SimpleRabbitListenerContainerFactory();
        configurer.configure(factory, connection);
        factory.setDefaultRequeueRejected(false);
        factory.setAdviceChain(RetryInterceptorBuilder.stateless()
                .retryPolicy(new SimpleRetryPolicy(3, Map.of(AmqpRejectAndDontRequeueException.class, false), true, true))
                .backOffOptions(1000, 2, 4000).recoverer((message, cause) -> {
                    // The default recoverer logs Message.toString(), which can include the payload.
                    throw new AmqpRejectAndDontRequeueException("RFQ event delivery rejected; inspect the DLQ");
                }).build());
        return factory;
    }
}
