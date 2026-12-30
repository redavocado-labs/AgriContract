package com.agricontract.inspection;

import com.agricontract.inspection.application.dto.Level15AssignmentCancelledCommand;
import com.agricontract.inspection.application.port.ProcessedEvents;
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
    private final ProcessedEvents receipts = mock(ProcessedEvents.class);
    private final ManageLevel15Assignments lifecycle = mock(ManageLevel15Assignments.class);
    private final HandleLevel15AssignmentCommand handler = new HandleLevel15AssignmentCommand(lifecycle, receipts, transactions,
            mock(com.agricontract.inspection.application.port.DeadLetterProposals.class));
    private final UUID eventId = UUID.randomUUID();
    private static final String EVENT_TYPE = "inspection.level1_5_cancelled";

    @Test void cancellationAndReceiptShareTransactionAndFailuresEscape() {
        Instant cancelledAt = Instant.parse("2026-12-01T00:00:00Z");
        when(receipts.claim(eventId, EVENT_TYPE)).thenAnswer(call -> {
            assertThat(active).isTrue(); return true;
        });
        doAnswer(call -> {
            assertThat(active).isTrue(); throw new IllegalStateException("outbox failed");
        }).when(lifecycle).cancel("contract", "milestone", cancelledAt, "correlation", eventId.toString());
        assertThatThrownBy(() -> handler.cancelled(new Level15AssignmentCancelledCommand("contract", "milestone", cancelledAt, "correlation", eventId, EVENT_TYPE)))
                .isInstanceOf(IllegalStateException.class).hasMessage("outbox failed");
        var order = inOrder(receipts, lifecycle);
        order.verify(receipts).claim(eventId, EVENT_TYPE);
        order.verify(lifecycle).cancel("contract", "milestone", cancelledAt, "correlation", eventId.toString());
        assertThat(active).isFalse();
    }

    @Test void requestIsInsideReceiptTransactionAndDuplicateCancellationIsSkipped() {
        var command = new Level15AssignmentRequestedCommand("contract", "milestone", 2, null,
                eventId, "correlation", "inspection.level1_5_requested");
        when(receipts.claim(eventId, command.eventType())).thenReturn(true);
        when(receipts.claim(eventId, EVENT_TYPE)).thenReturn(false);
        doAnswer(call -> { assertThat(active).isTrue(); return null; }).when(lifecycle).requested(command);
        handler.requested(command);
        handler.cancelled(new Level15AssignmentCancelledCommand("contract", "milestone", Instant.EPOCH, "correlation", eventId, EVENT_TYPE));
        verify(lifecycle).requested(command);
        verifyNoMoreInteractions(lifecycle);
    }
}
