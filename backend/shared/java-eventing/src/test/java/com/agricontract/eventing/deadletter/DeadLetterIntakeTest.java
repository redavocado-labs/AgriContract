package com.agricontract.eventing.deadletter;

import org.junit.jupiter.api.Test;
import org.springframework.amqp.ImmediateRequeueAmqpException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;

import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;

class DeadLetterIntakeTest {

    /** A DLQ has no DLX: anything but a requeue would lose the message. */
    @Test
    void aMessageThatCannotBeStored_goesBackToItsDlq_andTheCauseIsNotPassedOn() {
        DeadLetters deadLetters = mock(DeadLetters.class);
        doThrow(new IllegalStateException("row with private payload")).when(deadLetters).record(any());
        MessageProperties properties = new MessageProperties();
        properties.setConsumerQueue("test-svc.a.dlq");

        assertThatThrownBy(() -> new DeadLetterIntake(deadLetters, Duration.ZERO)
                .onMessage(new Message(new byte[0], properties)))
                .isInstanceOf(ImmediateRequeueAmqpException.class)
                .hasNoCause()
                .hasMessageNotContaining("private");
    }
}
