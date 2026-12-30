package com.agricontract.product.infrastructure.messaging;

import com.agricontract.product.infrastructure.config.RabbitMQConfig;
import com.rabbitmq.client.Connection;
import com.rabbitmq.client.ConnectionFactory;
import com.rabbitmq.client.impl.DefaultExceptionHandler;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;

import java.io.IOException;
import java.util.concurrent.TimeoutException;
import java.util.function.LongSupplier;

/**
 * Warns while dead letters wait for staff in dead_letter (#1086), or a product-svc DLQ holds messages that were not
 * moved there, so dead-lettered events do not sit there unnoticed. Passive counts
 * only, on an isolated connection that cannot close or block the consumer channels (same as reputation-service).
 */
@Slf4j
public class DlqMonitor {

    private final ConnectionFactory connections;
    private final int timeout;
    private final LongSupplier waiting;

    public DlqMonitor(ConnectionFactory source, int timeout, long intervalMillis, LongSupplier waiting) {
        if (timeout < 1000 || timeout > 10000 || intervalMillis < 30000 || intervalMillis > 3600000) {
            throw new IllegalArgumentException("DLQ monitor timing outside supported bounds");
        }
        this.timeout = timeout;
        this.waiting = waiting;
        // clone keeps broker/TLS credentials without changing the consumer configuration
        this.connections = source.clone();
        connections.setConnectionTimeout(timeout);
        connections.setHandshakeTimeout(timeout);
        connections.setChannelRpcTimeout(timeout);
        connections.setShutdownTimeout(timeout);
        connections.setAutomaticRecoveryEnabled(false);
        connections.setTopologyRecoveryEnabled(false);
        connections.setExceptionHandler(new DefaultExceptionHandler() {
            @Override
            public void handleUnexpectedConnectionDriverException(Connection connection, Throwable failure) {
                // the synchronous probe below reports the failure without the driver's raw exception message
            }
        });
    }

    @Scheduled(fixedDelayString = "${product.dlq-monitor.interval-ms:300000}",
            initialDelayString = "${product.dlq-monitor.interval-ms:300000}")
    public void checkDlqDepth() {
        checkWaiting();
        for (String queue : RabbitMQConfig.DLQS) {
            try {
                Connection connection = connections.newConnection("product-dlq-monitor");
                try {
                    var channel = connection.createChannel();
                    if (channel == null) {
                        throw new IOException("No monitor channel");
                    }
                    int count = channel.queueDeclarePassive(queue).getMessageCount();
                    if (count > 0) {
                        log.warn("event=product_dlq_nonempty queue={} messageCount={}", queue, count);
                    }
                } finally {
                    connection.abort(timeout);
                }
            } catch (IOException | TimeoutException | RuntimeException failure) {
                // never log broker exception details, credentials or message bodies
                log.warn("event=product_dlq_probe_failed queue={}", queue);
            }
        }
    }

    private void checkWaiting() {
        try {
            long count = waiting.getAsLong();
            if (count > 0) {
                log.warn("event=product_dead_letters_waiting count={}", count);
            }
        } catch (RuntimeException failure) {
            log.warn("event=product_dead_letters_count_failed error={}", failure.getClass().getSimpleName());
        }
    }
}
