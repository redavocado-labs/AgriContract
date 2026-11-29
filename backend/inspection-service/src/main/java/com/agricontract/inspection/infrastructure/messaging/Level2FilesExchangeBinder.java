package com.agricontract.inspection.infrastructure.messaging;

import com.agricontract.inspection.infrastructure.config.Level2FileRabbitConfiguration;
import com.rabbitmq.client.Channel;
import org.springframework.amqp.rabbit.connection.*;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import lombok.extern.slf4j.Slf4j;

/** D70: read/bind permissions on the File Service exchange; never configure that exchange. */
@Component @Slf4j
public class Level2FilesExchangeBinder implements ConnectionListener {
    private final ConnectionFactory connections;
    private volatile boolean bound;
    public Level2FilesExchangeBinder(ConnectionFactory connections) {
        this.connections = connections; connections.addConnectionListener(this);
    }
    @Override public void onCreate(Connection connection) { bound = false; }
    @Scheduled(initialDelayString="PT5S", fixedDelayString="${inspection.level2.files-bind-retry-interval:PT30S}")
    public void bindWhenDeclared() {
        if (bound) return;
        try (Connection connection = connections.createConnection(); Channel channel = connection.createChannel(false)) {
            channel.exchangeDeclarePassive(Level2FileRabbitConfiguration.FILES_EXCHANGE);
            channel.queueBind(Level2FileRabbitConfiguration.READY_QUEUE, Level2FileRabbitConfiguration.FILES_EXCHANGE, "file.ready");
            channel.queueBind(Level2FileRabbitConfiguration.NOTICE_QUEUE, Level2FileRabbitConfiguration.FILES_EXCHANGE, "file.email_notice");
            bound = true;
        } catch (Exception unavailable) {
            log.warn("event=inspection_files_exchange_not_bound");
        }
    }
}
