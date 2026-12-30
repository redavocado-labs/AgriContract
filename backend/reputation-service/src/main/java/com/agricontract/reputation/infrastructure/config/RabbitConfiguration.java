package com.agricontract.reputation.infrastructure.config;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.config.RetryInterceptorBuilder;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.boot.autoconfigure.amqp.SimpleRabbitListenerContainerFactoryConfigurer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.retry.policy.SimpleRetryPolicy;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.scheduling.annotation.EnableScheduling;
import com.agricontract.reputation.infrastructure.messaging.DlqMonitor;
@Configuration
@EnableScheduling
public class RabbitConfiguration {
    public static final String DLX = "agricontract.reputation.dlx";
    public static final String STRUCTURING_DETECTED = "analytics.structuring_pattern_detected";
    public static final String STRUCTURING_QUEUE = "reputation-svc." + STRUCTURING_DETECTED;
    public static final String STAFF_CHANGED = "user.staff_account_changed";
    public static final String STAFF_QUEUE = "reputation-svc." + STAFF_CHANGED;
    public static final List<String> EVENT_KEYS = List.of(
            "contract.settled", "milestone.dispute_resolved", "remedy.finalized", STRUCTURING_DETECTED);
    public static final List<String> DLQS = java.util.stream.Stream.concat(EVENT_KEYS.stream().map(key -> "reputation-svc." + key + ".dlq"),
            java.util.stream.Stream.of(STAFF_QUEUE + ".dlq")).toList();
    @Bean
    Declarables reputationBindings() {
        var exchange = new TopicExchange("agricontract.contracts", true, false);
        var analytics = new TopicExchange("agricontract.analytics", true, false);
        var dlx = new DirectExchange(DLX, true, false);
        List<Declarable> declarations = new ArrayList<>(List.of(exchange, analytics, dlx,
                new TopicExchange("agricontract.reputation", true, false)));
        for (String key : EVENT_KEYS) {
            String queueName = "reputation-svc." + key;
            var queue = QueueBuilder.durable(queueName).deadLetterExchange(dlx.getName()).build();
            var dlq = QueueBuilder.durable(queue.getName() + ".dlq").build();
            var source = STRUCTURING_DETECTED.equals(key) ? analytics : exchange;
            declarations.addAll(List.of(queue, dlq, BindingBuilder.bind(queue).to(source).with(key),
                    BindingBuilder.bind(dlq).to(dlx).with(key),
                    BindingBuilder.bind(dlq).to(dlx).with(queueName)));
        }
        var users = new TopicExchange("agricontract.user", true, false);
        var staffQueue = QueueBuilder.durable(STAFF_QUEUE).deadLetterExchange(DLX).build();
        var staffDlq = QueueBuilder.durable(STAFF_QUEUE + ".dlq").build();
        declarations.addAll(List.of(users, staffQueue, staffDlq,
                BindingBuilder.bind(staffQueue).to(users).with(STAFF_CHANGED),
                BindingBuilder.bind(staffDlq).to(dlx).with(STAFF_CHANGED),
                BindingBuilder.bind(staffDlq).to(dlx).with(STAFF_QUEUE)));
        return new Declarables(declarations);
    }
    @Bean
    @ConditionalOnProperty(name = "reputation.dlq-monitor.enabled", havingValue = "true", matchIfMissing = true)
    DlqMonitor reputationDlqMonitor(CachingConnectionFactory connection,
            @Value("${reputation.dlq-monitor.timeout-ms:3000}") int timeout,
            @Value("${reputation.dlq-monitor.interval-ms:300000}") long interval,
            org.springframework.jdbc.core.JdbcTemplate jdbc) {
        return new DlqMonitor(connection.getRabbitConnectionFactory(), timeout, interval, jdbc);
    }
    @Bean
    SimpleRabbitListenerContainerFactory deadLetterListenerContainerFactory(ConnectionFactory connection) {
        var factory = new SimpleRabbitListenerContainerFactory();
        factory.setConnectionFactory(connection);
        factory.setDefaultRequeueRejected(true);
        factory.setPrefetchCount(1);
        factory.setAdviceChain(RetryInterceptorBuilder.stateless().maxAttempts(3)
                .backOffOptions(1000, 2, 4000)
                .recoverer((message, cause) -> {
                    throw new org.springframework.amqp.ImmediateRequeueAmqpException("Dead letter persistence unavailable");
                }).build());
        factory.setContainerCustomizer(container -> container.setMessagePropertiesConverter(
                new org.springframework.amqp.rabbit.support.DefaultMessagePropertiesConverter() {
                    @Override
                    public MessageProperties toMessageProperties(com.rabbitmq.client.AMQP.BasicProperties source,
                            com.rabbitmq.client.Envelope envelope, String charset) {
                        var result = super.toMessageProperties(source, envelope, charset);
                        result.getHeaders().clear();
                        if (source.getHeaders() != null) result.setHeaders(source.getHeaders());
                        return result;
                    }
                }));
        return factory;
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
                    // Default recoverer logs Message.toString(), which can include an invalid payload.
                    throw new AmqpRejectAndDontRequeueException("Reputation fact delivery rejected; inspect the restricted DLQ");
                }).build());
        return factory;
    }
}
