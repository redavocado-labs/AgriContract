package com.agricontract.user.infrastructure.config;

import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

// Names and arguments are those of audit-service's RabbitConfiguration: RabbitMQ refuses a second declaration that
// differs, and then one of the two services cannot start its listener.
class AuditConsentQueueTest {

    @Test
    void declaresTheAuditQueue_itsDlq_andBothBindings() {
        Declarables declared = new RabbitConfiguration().auditConsentDeclarables(
                new TopicExchange("agricontract.user", true, false));

        assertThat(declared.getDeclarablesByType(Queue.class))
                .extracting(Queue::getName, Queue::isDurable, Queue::getArguments)
                .containsExactly(tuple("audit-svc.consent.changed", true,
                                Map.of("x-dead-letter-exchange", "agricontract.audit.dlx")),
                        tuple("audit-svc.consent.changed.dlq", true, Map.of()));
        assertThat(declared.getDeclarablesByType(Binding.class))
                .extracting(Binding::getExchange, Binding::getRoutingKey, Binding::getDestination)
                .containsExactly(tuple("agricontract.user", "consent.changed", "audit-svc.consent.changed"),
                        tuple("agricontract.audit.dlx", "consent.changed", "audit-svc.consent.changed.dlq"));
    }
}
