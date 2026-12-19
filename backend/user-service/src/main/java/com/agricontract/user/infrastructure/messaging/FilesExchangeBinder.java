package com.agricontract.user.infrastructure.messaging;

import com.agricontract.user.infrastructure.config.RabbitConfiguration;
import com.rabbitmq.client.Channel;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.connection.Connection;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.connection.ConnectionListener;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * D70: agricontract.files belongs to file-service, so user-service never declares it. Our file queues come from
 * {@link RabbitConfiguration}; this binds them once file-service has declared the exchange (passive check, then
 * queue.bind), retries until then, and binds again after a new connection. Same as product-service's binder.
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "user.files-binder.enabled", havingValue = "true", matchIfMissing = true)
public class FilesExchangeBinder implements ConnectionListener {

    private final ConnectionFactory connectionFactory;
    private volatile boolean bound;

    public FilesExchangeBinder(ConnectionFactory connectionFactory) {
        this.connectionFactory = connectionFactory;
        connectionFactory.addConnectionListener(this);
    }

    @Override
    public void onCreate(Connection connection) {
        bound = false;
    }

    @Scheduled(initialDelayString = "PT5S", fixedDelayString = "${user.files-binder.retry-interval:PT30S}")
    public void bindWhenDeclared() {
        if (bound) {
            return;
        }
        try (Connection connection = connectionFactory.createConnection();
             Channel channel = connection.createChannel(false)) {
            channel.exchangeDeclarePassive(RabbitConfiguration.FILES_EXCHANGE);
            channel.queueBind(RabbitConfiguration.FILE_READY_QUEUE, RabbitConfiguration.FILES_EXCHANGE,
                    RabbitConfiguration.FILE_READY_KEY);
            channel.queueBind(RabbitConfiguration.FILE_FAILED_QUEUE, RabbitConfiguration.FILES_EXCHANGE,
                    RabbitConfiguration.FILE_FAILED_KEY);
            bound = true;
            log.info("event=files_exchange_bound exchange={}", RabbitConfiguration.FILES_EXCHANGE);
        } catch (Exception e) {
            // 404 on the passive check: file-service has not declared its exchange yet
            log.warn("event=files_exchange_not_bound exchange={} reason={}", RabbitConfiguration.FILES_EXCHANGE,
                    e.getMessage());
        }
    }

    boolean isBound() {
        return bound;
    }
}
