package com.agricontract.contract.infrastructure.messaging;

import com.agricontract.eventing.deadletter.DeadLetters;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.core.Declarables;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Properties;

@Slf4j
@Component
@RequiredArgsConstructor
public class DlqMonitor {
    private final AmqpAdmin amqpAdmin;
    private final Declarables declarables;
    private final DeadLetters deadLetters;

    private List<String> dlqNames() {
        return declarables.getDeclarablesByType(Queue.class).stream()
                .map(Queue::getName)
                .filter(name -> name.endsWith(".dlq"))
                .toList();
    }

    @Scheduled(fixedDelay = 300000)
    public void checkDlqDepth() {
        checkWaiting();
        for (String dlq : dlqNames()) {
            // One broker error must not skip the other DLQs of this run (#992).
            try {
                Properties props = amqpAdmin.getQueueProperties(dlq);
                if (props == null) continue;
                Integer count = (Integer) props.get(RabbitAdmin.QUEUE_MESSAGE_COUNT);
                if (count != null && count > 0) {
                    log.warn("DLQ {} has {} message(s) not moved to dead_letter", dlq, count);
                }
            } catch (RuntimeException e) {
                log.warn("event=dlq_check_failed dlq={} reason={}", dlq, e.getMessage());
            }
        }
    }

    /** Dead letters moved to the table wait for staff there (#258). */
    private void checkWaiting() {
        try {
            long count = deadLetters.countWaiting();
            if (count > 0) {
                log.warn("event=dead_letters_waiting count={}", count);
            }
        } catch (RuntimeException e) {
            log.warn("event=dead_letters_count_failed error={}", e.getClass().getSimpleName());
        }
    }
}
