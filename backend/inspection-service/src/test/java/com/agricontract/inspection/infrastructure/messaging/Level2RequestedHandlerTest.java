package com.agricontract.inspection.infrastructure.messaging;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import com.agricontract.eventing.*;
import com.agricontract.eventing.inbox.ProcessedEventStore;
import com.agricontract.inspection.Level2Fixtures;
import com.agricontract.inspection.application.exception.InvalidEventPayloadException;
import com.agricontract.inspection.application.usecase.*;
import com.agricontract.inspection.testsupport.DirectTransactionRunner;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.amqp.core.Message;

class Level2RequestedHandlerTest {
    private final InitiateLevel2Inspection service = mock(InitiateLevel2Inspection.class);
    private final ProcessedEventStore processed = mock(ProcessedEventStore.class);
    private final DirectTransactionRunner tx = new DirectTransactionRunner();
    private final Level2RequestedHandler handler = new Level2RequestedHandler(service,processed,tx);
    @Test void sharedQueueDispatchesToLevel2WithoutCallingLevel15() {
        var l15 = mock(ManageLevel15Assignments.class);
        var codec = new EventEnvelopeCodec(); var request = Level2Fixtures.request(); var event = Level2Fixtures.event(request);
        when(processed.markProcessed("inspection.level2_requested",event)).thenReturn(true);
        new Level15RequestedConsumer(codec,new com.agricontract.inspection.application.usecase.HandleLevel15AssignmentCommand(l15,mock(com.agricontract.inspection.application.port.ProcessedEvents.class),tx,mock(com.agricontract.inspection.application.port.DeadLetterProposals.class)),handler).accept(new Message(codec.toJson(event).getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        verify(service).requested(request);
        verifyNoInteractions(l15);
    }
    @Test void acceptsOptionalOrganizationsAndKeepsRequest() {
        var request = Level2Fixtures.request(); var e = Level2Fixtures.event(request); var p = new HashMap<>(e.payload());
        p.put("buyerOrganizationId", null); p.put("sellerOrganizationId", UUID.randomUUID().toString());
        var extended = new EventEnvelope(e.eventId(),e.eventType(),1,e.occurredAt(),e.producer(),e.aggregateId(),e.correlationId(),null,null,p);
        when(processed.markProcessed("inspection.level2_requested",extended)).thenReturn(true);
        handler.accept(extended);
        verify(service).requested(request);
    }
    @ParameterizedTest @ValueSource(strings={"producer","version","missing","extra","actor","time","issue","role","buyerOrg","sellerOrg"})
    void invalidCommandIsNonRetryableAndNeverClaimsInbox(String kind) {
        var e = Level2Fixtures.event(Level2Fixtures.request()); var p = new HashMap<>(e.payload());
        switch(kind) {
            case "missing" -> p.remove("buyerId"); case "extra" -> p.put("eligible",true);
            case "actor" -> p.put("initiatedByActorId","invalid"); case "time" -> p.put("requestedAt","not-a-time");
            case "buyerOrg" -> p.put("buyerOrganizationId", "bad"); case "sellerOrg" -> p.put("sellerOrganizationId", 42);
            case "issue" -> p.put("issueType","OTHER"); case "role" -> p.put("contestedByRole","ARBITRATOR"); default -> { }
        }
        var invalid = new EventEnvelope(e.eventId(),e.eventType(),kind.equals("version") ? 2 : 1,e.occurredAt(),kind.equals("producer") ? "inspection-service" : e.producer(),e.aggregateId(),e.correlationId(),null,null,p);
        assertThatThrownBy(() -> handler.accept(invalid)).isInstanceOf(InvalidEventPayloadException.class);
        verifyNoInteractions(service,processed);
    }
    @Test void duplicateEventDoesNotInvokeApplication() {
        handler.accept(Level2Fixtures.event(Level2Fixtures.request())); verifyNoInteractions(service);
    }
}
