package com.agricontract.eventing.deadletter;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageDeliveryMode;
import org.springframework.amqp.core.MessageProperties;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class DeadMessageTest {

    private static final Instant NOW = Instant.parse("2026-12-30T03:00:00Z");
    private static final Instant DIED = Instant.parse("2026-12-30T01:02:03Z");
    private static final String EVENT_ID = "7f3a1c52-0b7e-4b7e-9a55-1d2f3a4b5c6d";

    private static Message dead(String body, String routingKey) {
        MessageProperties properties = new MessageProperties();
        properties.setConsumerQueue("test-svc.contract.signed.dlq");
        properties.setReceivedRoutingKey(routingKey);
        return new Message(body.getBytes(StandardCharsets.UTF_8), properties);
    }

    @Test
    void readsTheEnvelope_theQueueWithoutDlq_andTheTimeOfDeath() {
        Message message = dead("""
                {"eventId":"%s","eventType":"contract.signed","correlationId":"c-1",
                 "occurredAt":"2026-12-30T08:00:00+07:00"}""".formatted(EVENT_ID), "contract.signed");
        message.getMessageProperties().setHeader("x-death", List.of(Map.of("time", Date.from(DIED))));

        DeadMessage read = DeadMessage.from(message, NOW);

        assertThat(read.queue()).isEqualTo("test-svc.contract.signed");
        assertThat(read.originalRoutingKey()).isEqualTo("contract.signed");
        assertThat(read.eventId()).isEqualTo(EVENT_ID);
        assertThat(read.eventType()).isEqualTo("contract.signed");
        assertThat(read.correlationId()).isEqualTo("c-1");
        assertThat(read.occurredAt()).isEqualTo("2026-12-30T08:00:00+07:00");
        assertThat(read.failedAt()).isEqualTo(DIED);
    }

    @Test
    void aReplayedMessage_keepsItsFirstRoutingKey() {
        Message message = dead("{}", "test-svc.contract.signed");
        message.getMessageProperties().setHeader(DeadMessage.ORIGINAL_ROUTING_KEY_HEADER, "contract.signed");

        assertThat(DeadMessage.from(message, NOW).originalRoutingKey()).isEqualTo("contract.signed");
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "not json", "[1]", "null", "{\"eventId\":7,\"occurredAt\":\"yesterday\"}",
            "{\"eventId\":\"not-a-uuid\",\"occurredAt\":\"2026-12-30T10:00Z\"}"})
    void whatCannotBeRead_isNull(String body) {
        DeadMessage read = DeadMessage.from(dead(body, "contract.signed"), NOW);

        assertThat(read.eventId()).isNull();
        assertThat(read.eventType()).isNull();
        assertThat(read.occurredAt()).isNull();
        assertThat(read.failedAt()).isEqualTo(NOW);
    }

    @Test
    void theMessageSentAgain_isTheOnePublished_withoutTheDeathHeaders() {
        MessageProperties received = new MessageProperties();
        received.setContentType("application/json");
        received.setMessageId(EVENT_ID);
        received.setCorrelationId("c-1");
        received.setTimestamp(Date.from(DIED));
        received.setExpiration("1000");
        received.setUserId("guest");
        received.setHeader("tenant", "a");
        received.setHeader("attempt", 3);
        received.setHeader("x-death", List.of(Map.of("time", Date.from(DIED), "count", 1L)));
        received.setHeader("x-first-death-queue", "q");
        received.setHeader("x-last-death-reason", "rejected");
        byte[] body = "{\"a\":1}".getBytes(StandardCharsets.UTF_8);

        Message sent = StoredProperties.toMessage(body, StoredProperties.toJson(received), "contract.signed");

        assertThat(sent.getBody()).isSameAs(body);
        MessageProperties properties = sent.getMessageProperties();
        assertThat(properties.getHeaders()).containsOnly(Map.entry("tenant", "a"), Map.entry("attempt", 3),
                Map.entry(DeadMessage.ORIGINAL_ROUTING_KEY_HEADER, "contract.signed"));
        assertThat(properties.getContentType()).isEqualTo("application/json");
        assertThat(properties.getMessageId()).isEqualTo(EVENT_ID);
        assertThat(properties.getCorrelationId()).isEqualTo("c-1");
        assertThat(properties.getTimestamp()).isEqualTo(Date.from(DIED));
        assertThat(properties.getDeliveryMode()).isEqualTo(MessageDeliveryMode.PERSISTENT);
        assertThat(properties.getExpiration()).isNull();
        assertThat(properties.getUserId()).isNull();
    }
}
