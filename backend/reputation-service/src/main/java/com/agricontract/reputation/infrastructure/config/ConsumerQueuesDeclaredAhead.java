package com.agricontract.reputation.infrastructure.config;

import java.util.List;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * D23: retain governance events until Audit ingestion is deployed, without blocking the mandatory outbox.
 * Declarations match Audit's catalog queues exactly so its later declaration is a no-op.
 * Audit owns ingestion and monitoring of these queues; Reputation's DLQ monitor remains unchanged.
 */
@Configuration
public class ConsumerQueuesDeclaredAhead {
    public static final String GOVERNANCE_RECORDED = "reputation.governance_action_recorded";
    public static final String REPUTATION_EXCHANGE = "agricontract.reputation";
    public static final String AUDIT_QUEUE = "audit-svc." + GOVERNANCE_RECORDED;
    public static final String AUDIT_DLX = "agricontract.audit.dlx";
    public static final String AUDIT_DLQ = AUDIT_QUEUE + ".dlq";

    @Bean
    Declarables auditGovernanceQueueDeclaredAhead() {
        var exchange = new TopicExchange(REPUTATION_EXCHANGE, true, false);
        var dlx = new DirectExchange(AUDIT_DLX, true, false);
        var queue = QueueBuilder.durable(AUDIT_QUEUE).deadLetterExchange(AUDIT_DLX).build();
        var dlq = QueueBuilder.durable(AUDIT_DLQ).build();
        return new Declarables(List.of(exchange, dlx, queue, dlq,
                BindingBuilder.bind(queue).to(exchange).with(GOVERNANCE_RECORDED),
                BindingBuilder.bind(dlq).to(dlx).with(GOVERNANCE_RECORDED)));
    }
}
