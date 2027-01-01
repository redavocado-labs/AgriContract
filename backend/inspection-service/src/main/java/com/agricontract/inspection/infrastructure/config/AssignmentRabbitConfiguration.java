package com.agricontract.inspection.infrastructure.config;

import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import java.util.Map;
import java.util.List;
import com.agricontract.inspection.application.exception.InvalidEventPayloadException;
import com.agricontract.inspection.application.exception.UnknownLevel2OrganisationException;
import com.agricontract.inspection.infrastructure.messaging.DlqMonitor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.amqp.rabbit.config.RetryInterceptorBuilder;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.boot.autoconfigure.amqp.SimpleRabbitListenerContainerFactoryConfigurer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.retry.policy.SimpleRetryPolicy;

@Configuration
public class AssignmentRabbitConfiguration {
    public static final String KEY = "inspection.level1_5_requested";
    public static final String LEVEL2_KEY = "inspection.level2_requested";
    public static final String CANCEL_KEY = "inspection.level1_5_cancelled";
    public static final String QUEUE = "inspection-svc." + KEY;
    public static final String DLQ = QUEUE + ".dlq";
    public static final String DLX = "agricontract.inspection.dlx";
    public static final String STAFF_KEY = "user.staff_account_changed";
    public static final String STAFF_QUEUE = "inspection-svc." + STAFF_KEY;
    public static final String STAFF_DLQ = STAFF_QUEUE + ".dlq";
    public static final List<String> DLQS = List.of(DLQ, STAFF_DLQ, Level2FileRabbitConfiguration.READY_QUEUE + ".dlq",
            Level2FileRabbitConfiguration.NOTICE_QUEUE + ".dlq");

    @Bean
    @ConditionalOnProperty(name = "inspection.dlq-monitor.enabled", havingValue = "true", matchIfMissing = true)
    DlqMonitor dlqMonitor(CachingConnectionFactory connection,
            @Value("${inspection.dlq-monitor.timeout-ms:3000}") int timeoutMillis,
            org.springframework.jdbc.core.JdbcTemplate jdbc) {
        return new DlqMonitor(connection.getRabbitConnectionFactory(), DLQS, timeoutMillis, jdbc);
    }

    @Bean
    com.agricontract.eventing.deadletter.DeadLetterQueues deadLetterQueues() {
        return new com.agricontract.eventing.deadletter.DeadLetterQueues("inspection",
                List.of(QUEUE, STAFF_QUEUE, Level2FileRabbitConfiguration.READY_QUEUE, Level2FileRabbitConfiguration.NOTICE_QUEUE),
                java.util.Set.of(STAFF_QUEUE), STAFF_QUEUE);
    }

    @Bean
    Declarables assignmentBindings() {
        var exchange = new TopicExchange("agricontract.contracts", true, false);
        var userExchange = new TopicExchange("agricontract.user", true, false);
        var dlx = new DirectExchange(DLX, true, false);
        var queue = QueueBuilder.durable(QUEUE).deadLetterExchange(dlx.getName()).build();
        var dlq = QueueBuilder.durable(DLQ).build();
        var staffQueue = QueueBuilder.durable(STAFF_QUEUE).deadLetterExchange(dlx.getName()).build();
        var staffDlq = QueueBuilder.durable(STAFF_DLQ).build();
        return new Declarables(exchange, userExchange, dlx, queue, dlq, staffQueue, staffDlq,
                BindingBuilder.bind(staffQueue).to(userExchange).with(STAFF_KEY),
                BindingBuilder.bind(staffDlq).to(dlx).with(STAFF_KEY),
                BindingBuilder.bind(staffDlq).to(dlx).with(STAFF_QUEUE),
                BindingBuilder.bind(queue).to(exchange).with(KEY),
                BindingBuilder.bind(queue).to(exchange).with(LEVEL2_KEY),
                BindingBuilder.bind(queue).to(exchange).with(CANCEL_KEY),
                BindingBuilder.bind(dlq).to(dlx).with(KEY),
                BindingBuilder.bind(dlq).to(dlx).with(LEVEL2_KEY),
                BindingBuilder.bind(dlq).to(dlx).with(CANCEL_KEY),
                BindingBuilder.bind(dlq).to(dlx).with(QUEUE));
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
                    public org.springframework.amqp.core.MessageProperties toMessageProperties(
                            com.rabbitmq.client.AMQP.BasicProperties source,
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
                .retryPolicy(deliveryRetryPolicy())
                .backOffOptions(1000, 2, 4000).recoverer((message, cause) -> {
                    throw new AmqpRejectAndDontRequeueException("Assignment delivery rejected; inspect the restricted DLQ");
                }).build());
        return factory;
    }
    public static SimpleRetryPolicy deliveryRetryPolicy() {
        return new SimpleRetryPolicy(3, Map.of(AmqpRejectAndDontRequeueException.class, false,
                InvalidEventPayloadException.class, false, UnknownLevel2OrganisationException.class, false), true, true);
    }
}
