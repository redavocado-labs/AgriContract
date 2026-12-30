package com.agricontract.inspection.infrastructure.messaging;

import com.agricontract.inspection.application.port.ProcessedEvents;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.agricontract.inspection.application.dto.Level15AssignmentRequestedCommand;
import com.agricontract.inspection.testsupport.DirectTransactionRunner;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.Arguments;
import java.util.stream.Stream;
import com.agricontract.eventing.EventEnvelopeCodec;
import com.agricontract.inspection.application.usecase.ManageLevel15Assignments;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import com.agricontract.inspection.application.exception.InvalidEventPayloadException;
import org.springframework.amqp.core.Message;
import org.slf4j.LoggerFactory;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.doThrow;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThat;

class Level15RequestedConsumerTest {
    private final ManageLevel15Assignments lifecycle = mock(ManageLevel15Assignments.class);
    private final ProcessedEvents processed = mock(ProcessedEvents.class);
    private final DirectTransactionRunner transaction = new DirectTransactionRunner();
    @BeforeEach void setup() { when(processed.claim(any(), anyString())).thenReturn(true); }
    private final Level15RequestedConsumer consumer = new Level15RequestedConsumer(new EventEnvelopeCodec(), new com.agricontract.inspection.application.usecase.HandleLevel15AssignmentCommand(lifecycle, processed, transaction, mock(com.agricontract.inspection.application.port.DeadLetterProposals.class)), mock(Level2RequestedHandler.class));
    static final String VALID = """
            {"eventId":"1349fbf6-44b6-450c-b01d-4b5abaf7c326","eventType":"inspection.level1_5_requested",
             "correlationId":"1349fbf6-44b6-450c-b01d-4b5abaf7c329","eventVersion":1,"occurredAt":"2026-10-24T00:00:00Z","producer":"contract-service","aggregateId":"contract",
             "payload":{"contractId":"1349fbf6-44b6-450c-b01d-4b5abaf7c327","milestoneId":"1349fbf6-44b6-450c-b01d-4b5abaf7c328",
              "reason":"DISPUTE_ROUTED","reportDueBusinessDays":2,"initiatedByActorId":null,"requestedAt":"2026-10-24T00:00:00Z"}}
            """;
    @Test void validCanonicalEventUsesSharedCodecAndApplicationBoundary() {
        consumer.accept(message(VALID));
        var order = inOrder(processed, lifecycle);
        order.verify(processed).claim(eq(java.util.UUID.fromString("1349fbf6-44b6-450c-b01d-4b5abaf7c326")), eq("inspection.level1_5_requested"));
        order.verify(lifecycle).requested(new Level15AssignmentRequestedCommand(
                "1349fbf6-44b6-450c-b01d-4b5abaf7c327", "1349fbf6-44b6-450c-b01d-4b5abaf7c328",
                2, null, java.util.UUID.fromString("1349fbf6-44b6-450c-b01d-4b5abaf7c326"), "1349fbf6-44b6-450c-b01d-4b5abaf7c329", "inspection.level1_5_requested"));
    }
    @Test void plannedFieldsAreCarriedIntoTheApplicationCommand() {
        String planned = VALID.replace("\"requestedAt\":", "\"buyerOrganizationId\":\"1349fbf6-44b6-450c-b01d-4b5abaf7c331\",\"sellerOrganizationId\":\"1349fbf6-44b6-450c-b01d-4b5abaf7c330\",\"goods\":{\"productName\":\"coffee\",\"milestoneIndex\":1,\"committedQuantityKg\":100,\"issueType\":null,\"warehouseLocation\":null,\"qualityLimits\":{\"type\":\"ARABICA\",\"moisturePercent\":10,\"foreignMatterPercent\":1,\"blackBrokenBeansPercent\":2}},\"requestedAt\":");
        consumer.accept(message(planned));
        var command = org.mockito.ArgumentCaptor.forClass(Level15AssignmentRequestedCommand.class);
        verify(lifecycle).requested(command.capture());
        org.assertj.core.api.Assertions.assertThat(command.getValue().buyerOrganizationId()).isEqualTo("1349fbf6-44b6-450c-b01d-4b5abaf7c331");
        org.assertj.core.api.Assertions.assertThat(command.getValue().sellerOrganizationId()).isEqualTo("1349fbf6-44b6-450c-b01d-4b5abaf7c330");
        org.assertj.core.api.Assertions.assertThat(command.getValue().goods().productName()).isEqualTo("coffee");
    }
    @ParameterizedTest
    @MethodSource("correlationCases")
    void resolvesCorrelationForNotificationContract(String correlationField, String expected) {
        consumer.accept(message(VALID.replace("\"correlationId\":\"1349fbf6-44b6-450c-b01d-4b5abaf7c329\"", correlationField)));
        verify(lifecycle).requested(new Level15AssignmentRequestedCommand(
                "1349fbf6-44b6-450c-b01d-4b5abaf7c327", "1349fbf6-44b6-450c-b01d-4b5abaf7c328",
                2, null, java.util.UUID.fromString("1349fbf6-44b6-450c-b01d-4b5abaf7c326"), expected, "inspection.level1_5_requested"));
    }

    static Stream<Arguments> correlationCases() {
        String eventId = "1349fbf6-44b6-450c-b01d-4b5abaf7c326";
        return Stream.of(
                Arguments.of("\"correlationId\":null", eventId),
                Arguments.of("\"correlationId\":\"   \"", eventId),
                Arguments.of("\"correlationId\":\"req-abc\"", eventId),
                Arguments.of("\"correlationId\":\"1-1-1-1-1\"", eventId),
                Arguments.of("\"correlationId\":\"1349FBF6-44B6-450C-B01D-4B5ABAF7C329\"", "1349FBF6-44B6-450C-B01D-4B5ABAF7C329"));
    }
    @Test void invalidCorrelationIsNotLogged() {
        var logger = (Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
        var logs = new ListAppender<ILoggingEvent>();
        logs.start();
        logger.addAppender(logs);
        try {
            consumer.accept(message(VALID.replace("1349fbf6-44b6-450c-b01d-4b5abaf7c329", "private-untrusted-correlation")));
            assertThat(logs.list).noneMatch(entry -> entry.getFormattedMessage().contains("private-untrusted-correlation"));
            verify(lifecycle).requested(new Level15AssignmentRequestedCommand(
                    "1349fbf6-44b6-450c-b01d-4b5abaf7c327", "1349fbf6-44b6-450c-b01d-4b5abaf7c328",
                    2, null, java.util.UUID.fromString("1349fbf6-44b6-450c-b01d-4b5abaf7c326"), "1349fbf6-44b6-450c-b01d-4b5abaf7c326", "inspection.level1_5_requested"));
        } finally {
            logger.detachAppender(logs);
            logs.stop();
        }
    }
    @Test void missingCorrelationUsesSourceEventId() {
        consumer.accept(message(VALID.replace("\"correlationId\":\"1349fbf6-44b6-450c-b01d-4b5abaf7c329\",", "")));
        verify(lifecycle).requested(new Level15AssignmentRequestedCommand(
                "1349fbf6-44b6-450c-b01d-4b5abaf7c327", "1349fbf6-44b6-450c-b01d-4b5abaf7c328",
                2, null, java.util.UUID.fromString("1349fbf6-44b6-450c-b01d-4b5abaf7c326"), "1349fbf6-44b6-450c-b01d-4b5abaf7c326", "inspection.level1_5_requested"));
    }
    @Test void malformedAndInspectorOverridePayloadsAreRejectedWithoutMutation() {
        for (String invalid : new String[]{"{", VALID.replace("\"eventVersion\":1", "\"eventVersion\":1.5"),
                VALID.replace("\"reportDueBusinessDays\":2", "\"reportDueBusinessDays\":0"),
                VALID.replace("\"initiatedByActorId\":null,", ""),
                VALID.replace("\"requestedAt\":", "\"inspectorId\":\"chosen\",\"requestedAt\":"),
                VALID.replace("contract-service", "ADMIN"),
                VALID.replace("contract-service", "OPERATOR"),
                VALID.replace("contract-service", "ARBITRATOR")}) {
            assertThatThrownBy(() -> consumer.accept(message(invalid))).isInstanceOf(InvalidEventPayloadException.class);
        }
        verifyNoInteractions(lifecycle, processed);
    }
    @Test void databaseOrDependencyFailuresRemainRetryable() {
        doThrow(new IllegalStateException("unavailable")).when(lifecycle).requested(any());
        assertThatThrownBy(() -> consumer.accept(message(VALID))).isInstanceOf(IllegalStateException.class);
    }
    @Test void duplicateClaimDoesNotInvokeUseCase() {
        when(processed.claim(any(), anyString())).thenReturn(false);
        consumer.accept(message(VALID));
        verifyNoInteractions(lifecycle);
    }

    @Test void cancellationMapsIdentityAndPayloadToApplicationCommandBeforeClaim() {
        var codec = new EventEnvelopeCodec();
        var original = codec.parse(VALID.getBytes(StandardCharsets.UTF_8));
        var cancelledAt = java.time.Instant.parse("2026-10-24T00:01:00Z");
        var event = new com.agricontract.eventing.EventEnvelope(original.eventId(), "inspection.level1_5_cancelled",
                original.eventVersion(), original.occurredAt(), original.producer(), original.aggregateId(),
                original.correlationId(), null, null, java.util.Map.of("contractId", original.payload().get("contractId"),
                "milestoneId", original.payload().get("milestoneId"), "reason", "DISPUTE_SETTLED", "cancelledAt", cancelledAt.toString()));
        consumer.accept(message(codec.toJson(event)));
        var order = inOrder(processed, lifecycle);
        order.verify(processed).claim(event.eventId(), event.eventType());
        order.verify(lifecycle).cancel("1349fbf6-44b6-450c-b01d-4b5abaf7c327", "1349fbf6-44b6-450c-b01d-4b5abaf7c328",
                cancelledAt, original.correlationId(), original.eventId().toString());
    }

    @ParameterizedTest
    @MethodSource("invalidFields")
    void rejectsInvalidContractFields(String invalid) {
        assertThatThrownBy(() -> consumer.accept(message(invalid))).isInstanceOf(InvalidEventPayloadException.class);
        verifyNoInteractions(lifecycle, processed);
    }

    static Stream<String> invalidFields() {
        return Stream.of(
                VALID.replace("1349fbf6-44b6-450c-b01d-4b5abaf7c326", "bad-event-id"),
                VALID.replace("inspection.level1_5_requested", "other.event"),
                VALID.replace("\"eventVersion\":1", "\"eventVersion\":2"),
                VALID.replace("DISPUTE_ROUTED", "UNKNOWN"),
                VALID.replace("\"reportDueBusinessDays\":2", "\"reportDueBusinessDays\":31"),
                VALID.replace("\"reportDueBusinessDays\":2", "\"reportDueBusinessDays\":\"2\""),
                VALID.replace("\"reportDueBusinessDays\":2", "\"reportDueBusinessDays\":2.5"),
                VALID.replace("1349fbf6-44b6-450c-b01d-4b5abaf7c327", "bad-contract"),
                VALID.replace("1349fbf6-44b6-450c-b01d-4b5abaf7c328", "bad-milestone"),
                VALID.replace("\"initiatedByActorId\":null", "\"initiatedByActorId\":\"bad-actor\""),
                VALID.replace("\"initiatedByActorId\":null", "\"initiatedByActorId\":42"),
                VALID.replace("\"requestedAt\":\"2026-10-24T00:00:00Z\"", "\"requestedAt\":\"bad-date\""),
                VALID.replace("\"reason\":\"DISPUTE_ROUTED\"", "\"reason\":null"));
    }
    @Test void optionalSignedFieldsAreMappedToTypedCommandsWithoutInventingMissingFields() throws Exception {
        var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
        var envelope = (com.fasterxml.jackson.databind.node.ObjectNode) mapper.readTree(VALID);
        var payload = (com.fasterxml.jackson.databind.node.ObjectNode) envelope.get("payload");
        payload.put("buyerOrganizationId", "1349fbf6-44b6-450c-b01d-4b5abaf7c330");
        payload.set("goods", mapper.readTree(GOODS));
        consumer.accept(message(envelope.toString()));
        var capture = org.mockito.ArgumentCaptor.forClass(Level15AssignmentRequestedCommand.class);
        verify(lifecycle).requested(capture.capture());
        var command = capture.getValue();
        assertThat(command.buyerOrganizationId()).isEqualTo("1349fbf6-44b6-450c-b01d-4b5abaf7c330");
        assertThat(command.sellerOrganizationId()).isNull();
        assertThat(command.goods().committedQuantityKg()).isEqualByComparingTo("100.125");
        assertThat(command.goods().issueType()).isNull();
    }
    @Test void signedQuantitiesRetainDecimalPrecisionFromEventBytes() {
        String body = VALID.replace("\"requestedAt\":", "\"goods\":" + GOODS.replace("100.125", "100.123456789012345678901") + ",\"requestedAt\":");
        consumer.accept(message(body));
        var capture = org.mockito.ArgumentCaptor.forClass(Level15AssignmentRequestedCommand.class);
        verify(lifecycle).requested(capture.capture());
        assertThat(capture.getValue().goods().committedQuantityKg()).isEqualByComparingTo("100.123456789012345678901");
    }
    @Test void malformedPlannedSnapshotsAreRejectedBeforeReceiptClaim() throws Exception {
        var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
        for (String goods : new String[]{"null", "{}", GOODS.replace("100.125", "0"),
                GOODS.replace("100.125", "\"100\""), GOODS.replace("\"milestoneIndex\":1", "\"milestoneIndex\":1.5"),
                GOODS.replace("ROBUSTA", "UNKNOWN"), GOODS.replace("12.5", "101"),
                GOODS.replace("\"issueType\":null", "\"issueType\":\"UNKNOWN\""),
                GOODS.replace("\"warehouseLocation\":null,", ""),
                GOODS.replace("\"productName\":\"Coffee\"", "\"productName\":\"\""),
                GOODS.replace("\"productName\":", "\"sellerName\":\"private\",\"productName\":" )}) {
            var envelope = (com.fasterxml.jackson.databind.node.ObjectNode) mapper.readTree(VALID);
            ((com.fasterxml.jackson.databind.node.ObjectNode) envelope.get("payload")).set("goods", mapper.readTree(goods));
            assertThatThrownBy(() -> consumer.accept(message(envelope.toString()))).isInstanceOf(InvalidEventPayloadException.class);
        }
        for (String value : new String[]{"null", "42", "\"not-an-id\""}) {
            var envelope = (com.fasterxml.jackson.databind.node.ObjectNode) mapper.readTree(VALID);
            ((com.fasterxml.jackson.databind.node.ObjectNode) envelope.get("payload")).set("sellerOrganizationId", mapper.readTree(value));
            assertThatThrownBy(() -> consumer.accept(message(envelope.toString()))).isInstanceOf(InvalidEventPayloadException.class);
        }
        verifyNoInteractions(lifecycle, processed);
    }
    private static final String GOODS = """
            {"productName":"Coffee","milestoneIndex":1,"committedQuantityKg":100.125,"issueType":null,
            "warehouseLocation":null,"qualityLimits":{"type":"ROBUSTA","moisturePercent":12.5,
            "foreignMatterPercent":0,"blackBrokenBeansPercent":1}}
            """;
    private static Message message(String json) { return new Message(json.getBytes(StandardCharsets.UTF_8)); }
}
