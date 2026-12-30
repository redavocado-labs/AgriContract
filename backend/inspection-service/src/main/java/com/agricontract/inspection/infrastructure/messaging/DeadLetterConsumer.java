package com.agricontract.inspection.infrastructure.messaging;

import com.agricontract.eventing.EventEnvelope;
import com.agricontract.eventing.EventEnvelopeCodec;
import com.agricontract.eventing.InvalidEnvelopeException;
import com.agricontract.inspection.infrastructure.config.AssignmentRabbitConfiguration;
import com.agricontract.inspection.infrastructure.persistence.JdbcDeadLetterStore;
import com.rabbitmq.client.LongString;
import com.rabbitmq.client.impl.ValueWriter;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;

@Component
public class DeadLetterConsumer {
    private final JdbcDeadLetterStore store;
    private final EventEnvelopeCodec codec;

    public DeadLetterConsumer(JdbcDeadLetterStore store, EventEnvelopeCodec codec) {
        this.store = store;
        this.codec = codec;
    }

    @RabbitListener(queues = "#{T(com.agricontract.inspection.infrastructure.config.AssignmentRabbitConfiguration).DLQS}",
            containerFactory = "deadLetterListenerContainerFactory",
            autoStartup = "${inspection.dead-letter-ingestion.enabled:${spring.rabbitmq.listener.simple.auto-startup:true}}")
    public void accept(Message message) throws IOException {
        var properties = message.getMessageProperties();
        String dlq = properties.getConsumerQueue();
        if (!AssignmentRabbitConfiguration.DLQS.contains(dlq)) throw new IllegalArgumentException("Unknown dead letter queue");
        String queue = dlq.substring(0, dlq.length() - 4);
        Object original = properties.getHeaders().get("x-original-routing-key");
        String routingKey = original instanceof LongString value
                ? new String(value.getBytes(), StandardCharsets.UTF_8)
                : original instanceof String value ? value : properties.getReceivedRoutingKey();
        if (routingKey == null || routingKey.length() > 255) throw new IllegalArgumentException("Invalid routing key");
        EventEnvelope event;
        try {
            event = codec.parse(message.getBody());
        } catch (InvalidEnvelopeException | IllegalArgumentException invalid) {
            event = null; // Retain malformed bytes; they cannot be replayed but can be parked.
        }
        var bytes = new ByteArrayOutputStream();
        new ValueWriter(new DataOutputStream(bytes)).writeTable(properties.getHeaders());
        store.ingest(queue, routingKey, message.getBody(), bytes.toByteArray(), event);
    }
}
