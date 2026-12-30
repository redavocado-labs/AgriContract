package com.agricontract.eventing.deadletter;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.ImmediateRequeueAmqpException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageListener;

import java.time.Duration;
import java.time.Instant;

/**
 * Moves every message of the service's DLQs into dead_letter. The container acks once this returned; a message that
 * could not be stored goes back to its DLQ after a pause, never away: a DLQ has no DLX of its own.
 */
@Slf4j
@RequiredArgsConstructor
class DeadLetterIntake implements MessageListener {

    private final DeadLetters deadLetters;
    private final Duration retryDelay;

    @Override
    public void onMessage(Message message) {
        try {
            deadLetters.record(DeadMessage.from(message, Instant.now()));
        } catch (RuntimeException e) {
            // Only the class: a driver message can quote the row, which holds the payload.
            log.error("event=dead_letter_not_stored queue={} error={}",
                    message.getMessageProperties().getConsumerQueue(), e.getClass().getSimpleName());
            try {
                Thread.sleep(retryDelay.toMillis());
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
            throw new ImmediateRequeueAmqpException("Dead letter not stored, it stays in the DLQ");
        }
    }
}
