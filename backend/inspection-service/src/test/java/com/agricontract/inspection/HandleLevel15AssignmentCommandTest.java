package com.agricontract.inspection;

import com.agricontract.eventing.EventEnvelope;
import com.agricontract.eventing.inbox.ProcessedEventStore;
import com.agricontract.inspection.application.dto.Level15AssignmentRequestedCommand;
import com.agricontract.inspection.application.usecase.*;
import com.agricontract.inspection.testsupport.DirectTransactionRunner;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class HandleLevel15AssignmentCommandTest {
    private final AtomicBoolean active = new AtomicBoolean();
    private final DirectTransactionRunner transactions = new DirectTransactionRunner() {
        @Override public void inReadCommittedTransaction(Runnable work) {
            assertThat(active.getAndSet(true)).isFalse();
            try { work.run(); } finally { active.set(false); }
        }
    };
    private final ProcessedEventStore receipts = mock(ProcessedEventStore.class);
    private final ManageLevel15Assignments lifecycle = mock(ManageLevel15Assignments.class);
    private final HandleLevel15AssignmentCommand handler = new HandleLevel15AssignmentCommand(lifecycle, receipts, transactions);
    private final EventEnvelope event = mock(EventEnvelope.class);

    @Test void cancellationAndReceiptShareTransactionAndFailuresEscape() {
        UUID eventId = UUID.randomUUID();
        Instant cancelledAt = Instant.parse("2026-12-01T00:00:00Z");
        when(event.eventId()).thenReturn(eventId);
        when(receipts.markProcessed("inspection.level1_5_requested", event)).thenAnswer(call -> {
            assertThat(active).isTrue(); return true;
        });
        doAnswer(call -> {
            assertThat(active).isTrue(); throw new IllegalStateException("outbox failed");
        }).when(lifecycle).cancel("contract", "milestone", cancelledAt, "correlation", eventId.toString());
        assertThatThrownBy(() -> handler.cancelled(event, "contract", "milestone", cancelledAt, "correlation"))
                .isInstanceOf(IllegalStateException.class).hasMessage("outbox failed");
        var order = inOrder(receipts, lifecycle);
        order.verify(receipts).markProcessed("inspection.level1_5_requested", event);
        order.verify(lifecycle).cancel("contract", "milestone", cancelledAt, "correlation", eventId.toString());
        assertThat(active).isFalse();
    }

    @Test void requestIsInsideReceiptTransactionAndDuplicateCancellationIsSkipped() {
        var command = mock(Level15AssignmentRequestedCommand.class);
        when(receipts.markProcessed("inspection.level1_5_requested", event)).thenReturn(true).thenReturn(false);
        doAnswer(call -> { assertThat(active).isTrue(); return null; }).when(lifecycle).requested(command);
        handler.requested(event, command);
        handler.cancelled(event, "contract", "milestone", Instant.EPOCH, "correlation");
        verify(lifecycle).requested(command);
        verifyNoMoreInteractions(lifecycle);
    }
}
