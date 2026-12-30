package com.agricontract.product.infrastructure.config;

import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

// The names and arguments are those of rfq-service's RabbitConfiguration: RabbitMQ refuses a second declaration that
// differs, and then one of the two services cannot start its listener.
class ConsumerQueuesDeclaredAheadTest {

    private final Declarables declared = new ConsumerQueuesDeclaredAhead().rfqListingChangedDeclarables();

    @Test
    void declaresTheRfqQueue_itsDlq_andBothBindings() {
        assertThat(declared.getDeclarablesByType(Queue.class))
                .extracting(Queue::getName, Queue::isDurable, Queue::getArguments)
                .containsExactly(
                        tuple("rfq-svc.listing.changed", true,
                                Map.of("x-dead-letter-exchange", "agricontract.rfq.dlx")),
                        tuple("rfq-svc.listing.changed.dlq", true, Map.of()));
        assertThat(declared.getDeclarablesByType(DirectExchange.class))
                .extracting(DirectExchange::getName, DirectExchange::isDurable, DirectExchange::isAutoDelete)
                .containsExactly(tuple("agricontract.rfq.dlx", true, false));
        assertThat(declared.getDeclarablesByType(Binding.class))
                .extracting(Binding::getExchange, Binding::getRoutingKey, Binding::getDestination)
                .containsExactly(
                        tuple("agricontract.events", "listing.changed", "rfq-svc.listing.changed"),
                        tuple("agricontract.rfq.dlx", "listing.changed", "rfq-svc.listing.changed.dlq"));
    }
}
