package com.agricontract.user.infrastructure.messaging;

import com.rabbitmq.client.Connection;
import com.rabbitmq.client.ConnectionFactory;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;

import java.util.List;
import java.util.function.LongSupplier;

/**
 * Warns while dead letters wait for staff in dead_letter (#1086), or a DLQ holds messages that were not moved there, so
 * a rejected lock event is noticed instead of sitting there. Passive count on
 * its own short-lived connection: it cannot block or close the consumer's channels. Same approach as bank-service.
 */
@Slf4j
public class DlqMonitor {

    private final ConnectionFactory connections;
    private final List<String> queues;
    private final int timeoutMillis;
    private final LongSupplier waiting;

    public DlqMonitor(ConnectionFactory source, List<String> queues, int timeoutMillis,
                      LongSupplier waiting) {
        this.connections = source.clone();
        this.connections.setConnectionTimeout(timeoutMillis);
        this.connections.setHandshakeTimeout(timeoutMillis);
        this.connections.setChannelRpcTimeout(timeoutMillis);
        this.connections.setAutomaticRecoveryEnabled(false);
        this.connections.setTopologyRecoveryEnabled(false);
        this.queues = queues;
        this.timeoutMillis = timeoutMillis;
        this.waiting = waiting;
    }

    @Scheduled(fixedDelayString = "${user.dlq-monitor.interval-ms:300000}",
            initialDelayString = "${user.dlq-monitor.interval-ms:300000}")
    public void checkDlqDepth() {
        checkWaiting();
        for (String queue : queues) {
            try {
                Connection connection = connections.newConnection("user-dlq-monitor");
                try {
                    int count = connection.createChannel().queueDeclarePassive(queue).getMessageCount();
                    if (count > 0) {
                        log.warn("event=user_dlq_nonempty queue={} messageCount={}", queue, count);
                    }
                } finally {
                    connection.abort(timeoutMillis);
                }
            } catch (Exception e) {
                // Never log broker details or message bodies.
                log.warn("event=user_dlq_probe_failed queue={}", queue);
            }
        }
    }

    private void checkWaiting() {
        try {
            long count = waiting.getAsLong();
            if (count > 0) {
                log.warn("event=user_dead_letters_waiting count={}", count);
            }
        } catch (RuntimeException failure) {
            log.warn("event=user_dead_letters_count_failed error={}", failure.getClass().getSimpleName());
        }
    }
}
