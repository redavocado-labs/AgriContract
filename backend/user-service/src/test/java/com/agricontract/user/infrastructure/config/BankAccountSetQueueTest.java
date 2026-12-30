package com.agricontract.user.infrastructure.config;

import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.TopicExchange;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

// Names and arguments follow bank-service's RabbitConfiguration.commandQueue: RabbitMQ refuses a second declaration
// that differs.
class BankAccountSetQueueTest {

    @Test
    void declaresTheBankQueue_itsDlq_andBothBindings() {
        String key = "user.organization_bank_account_set";
        Declarables declared = new RabbitConfiguration().bankAccountSetDeclarables(
                new TopicExchange("agricontract.user", true, false));

        assertThat(declared.getDeclarablesByType(Queue.class))
                .extracting(Queue::getName, Queue::isDurable, Queue::getArguments)
                .containsExactly(tuple("bank-svc." + key, true,
                                Map.of("x-dead-letter-exchange", "agricontract.bank.dlx")),
                        tuple("bank-svc." + key + ".dlq", true, Map.of()));
        assertThat(declared.getDeclarablesByType(Binding.class))
                .extracting(Binding::getExchange, Binding::getRoutingKey, Binding::getDestination)
                .containsExactly(tuple("agricontract.user", key, "bank-svc." + key),
                        tuple("agricontract.bank.dlx", key, "bank-svc." + key + ".dlq"));
    }
}
