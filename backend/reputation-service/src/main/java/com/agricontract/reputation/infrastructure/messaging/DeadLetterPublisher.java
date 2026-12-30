package com.agricontract.reputation.infrastructure.messaging;

import com.rabbitmq.client.impl.ValueReader;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.util.concurrent.TimeUnit;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Component;

@Component
public class DeadLetterPublisher {
    private final RabbitTemplate rabbit;
    private final CachingConnectionFactory connection;

    public DeadLetterPublisher(CachingConnectionFactory connection) {
        this.connection = connection;
        rabbit = new RabbitTemplate(connection);
        rabbit.setMandatory(true);
        rabbit.setReturnsCallback(returned -> { });
    }

    public void publish(String queue, String routingKey, byte[] body, byte[] encodedHeaders) {
        if (!connection.isPublisherConfirms() || connection.isSimplePublisherConfirms() || !connection.isPublisherReturns())
            throw new Unavailable();
        try {
            var headers = new ValueReader(new DataInputStream(new ByteArrayInputStream(encodedHeaders))).readTable();
            var properties = new MessageProperties();
            properties.setHeaders(headers);
            properties.setHeader("x-original-routing-key", routingKey);
            properties.setDeliveryMode(MessageDeliveryMode.PERSISTENT);
            var correlation = new CorrelationData();
            rabbit.send("", queue, new Message(body, properties), correlation);
            var confirm = correlation.getFuture().get(5, TimeUnit.SECONDS);
            if (!confirm.isAck() || correlation.getReturned() != null) throw new Unavailable();
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new Unavailable();
        } catch (Exception failure) {
            throw new Unavailable();
        }
    }

    public static class Unavailable extends RuntimeException { }
}
