package com.agricontract.eventing.deadletter;

import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/** Sends a message to one queue through the default exchange, so that no other service receives it again. */
class DeadLetterSender {

    private final RabbitTemplate rabbitTemplate;
    private final Duration confirmTimeout;

    /** @param rabbitTemplate mandatory, on a connection factory with correlated confirms and returns */
    DeadLetterSender(RabbitTemplate rabbitTemplate, Duration confirmTimeout) {
        this.rabbitTemplate = rabbitTemplate;
        this.confirmTimeout = confirmTimeout;
    }

    /** Returns only once the broker confirmed that the queue has the message. */
    void send(String queue, Message message) throws Exception {
        CorrelationData correlation = new CorrelationData(UUID.randomUUID().toString());
        rabbitTemplate.send("", queue, message, correlation);
        CorrelationData.Confirm confirm =
                correlation.getFuture().get(confirmTimeout.toMillis(), TimeUnit.MILLISECONDS);
        if (!confirm.isAck()) {
            throw new IllegalStateException("Broker nacked the message");
        }
        if (correlation.getReturned() != null) {
            throw new IllegalStateException("The queue does not exist");
        }
    }
}
