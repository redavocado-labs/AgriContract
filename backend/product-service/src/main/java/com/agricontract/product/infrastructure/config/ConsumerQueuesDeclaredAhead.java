package com.agricontract.product.infrastructure.config;

import com.agricontract.product.infrastructure.messaging.OutboxListingChangePublisher;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * The rfq-service queue for {@code listing.changed}. The outbox poller publishes with mandatory=true and stops its
 * batch on an event no queue receives, so without this queue the first listing written before rfq-service has ever
 * started would hold back every later event, seller mails included. Declared exactly as rfq-service declares it
 * (its RabbitConfiguration), so either service may start first and the other declaration is a no-op.
 */
@Configuration
public class ConsumerQueuesDeclaredAhead {

    static final String RFQ_LISTING_CHANGED_QUEUE = "rfq-svc." + OutboxListingChangePublisher.EVENT_TYPE;
    static final String RFQ_DLX = "agricontract.rfq.dlx";

    @Bean
    public Declarables rfqListingChangedDeclarables() {
        TopicExchange events = new TopicExchange("agricontract.events", true, false);
        DirectExchange dlx = new DirectExchange(RFQ_DLX, true, false);
        Queue queue = QueueBuilder.durable(RFQ_LISTING_CHANGED_QUEUE).deadLetterExchange(RFQ_DLX).build();
        Queue dlq = QueueBuilder.durable(RFQ_LISTING_CHANGED_QUEUE + ".dlq").build();
        return new Declarables(events, dlx, queue, dlq,
                BindingBuilder.bind(queue).to(events).with(OutboxListingChangePublisher.EVENT_TYPE),
                BindingBuilder.bind(dlq).to(dlx).with(OutboxListingChangePublisher.EVENT_TYPE));
    }
}
