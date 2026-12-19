package com.agricontract.rfq.infrastructure.config;

import com.agricontract.rfq.infrastructure.messaging.DlqMonitor;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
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
 * exchange agricontract.events. rfq-service's own events go out on agricontract.rfq (D150).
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
    public static final List<String> DLQS = new ArrayList<>();

    static {
        CONTRACT_KEYS.forEach(key -> DLQS.add(QUEUE_PREFIX + key + ".dlq"));
        DLQS.add(LISTING_CHANGED_QUEUE + ".dlq");
    }

    @Bean
    Declarables rfqBindings() {
        var contracts = new TopicExchange(CONTRACTS_EXCHANGE, true, false);
        var product = new TopicExchange(PRODUCT_EXCHANGE, true, false);
        var dlx = new DirectExchange(DLX, true, false);
        List<Declarable> declarations = new ArrayList<>(List.of(contracts, product, dlx,
                new TopicExchange(RFQ_EXCHANGE, true, false)));
        for (String key : CONTRACT_KEYS) {
            bind(declarations, contracts, dlx, key);
        }
        bind(declarations, product, dlx, "listing.changed");
        return new Declarables(declarations);
    }

    private static void bind(List<Declarable> declarations, TopicExchange source, DirectExchange dlx, String key) {
        var queue = QueueBuilder.durable(QUEUE_PREFIX + key).deadLetterExchange(dlx.getName()).build();
        var dlq = QueueBuilder.durable(queue.getName() + ".dlq").build();
        declarations.addAll(List.of(queue, dlq, BindingBuilder.bind(queue).to(source).with(key),
                BindingBuilder.bind(dlq).to(dlx).with(key)));
    }

    @Bean
    @ConditionalOnProperty(name = "rfq.dlq-monitor.enabled", havingValue = "true", matchIfMissing = true)
    DlqMonitor rfqDlqMonitor(CachingConnectionFactory connection,
                             @Value("${rfq.dlq-monitor.timeout-ms:3000}") int timeout,
                             @Value("${rfq.dlq-monitor.interval-ms:300000}") long interval) {
        return new DlqMonitor(connection.getRabbitConnectionFactory(), timeout, interval);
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
