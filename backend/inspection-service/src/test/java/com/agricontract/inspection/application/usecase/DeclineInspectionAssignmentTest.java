package com.agricontract.inspection.application.usecase;

import com.agricontract.inspection.application.port.*;
import com.agricontract.inspection.testsupport.DirectTransactionRunner;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class DeclineInspectionAssignmentTest {
    private final Level2Identity identity = mock(Level2Identity.class);
    private final AssignmentDeclineReceipts receipts = mock(AssignmentDeclineReceipts.class);
    private final ManageLevel15Assignments assignments = mock(ManageLevel15Assignments.class);
    private final AtomicBoolean active = new AtomicBoolean();
    private final DirectTransactionRunner transactions = new DirectTransactionRunner() {
        @Override public void inReadCommittedTransaction(Runnable work) {
            assertThat(active.getAndSet(true)).isFalse();
            try { work.run(); } finally { active.set(false); }
        }
    };
    private final DeclineInspectionAssignment decline = new DeclineInspectionAssignment(identity, transactions, receipts, assignments);
    private final String inspector = id(), commission = id(), key = id();

    @Test void identityAndExactRoleAreRequiredEvenWithoutHttp() {
        assertThatThrownBy(() -> decline.decline(commission, key, "Busy")).hasMessage("UNAUTHORIZED");
        for (String role : Set.of("ADMIN", "OPERATOR", "ARBITRATOR", "BUYER", "SELLER")) {
            when(identity.current()).thenReturn(new Level2Identity.Actor(inspector, Set.of(role)));
            assertThatThrownBy(() -> decline.decline(commission, key, "Busy")).hasMessage("FORBIDDEN");
        }
        verifyNoInteractions(receipts, assignments);
    }

    @Test void receiptAndReassignmentShareOneTransactionAndReplayDoesNotReassign() {
        authenticate();
        when(receipts.claim(inspector, key, commission, "Busy")).thenAnswer(call -> {
            assertThat(active).isTrue(); return new AssignmentDeclineReceipts.Receipt(commission, "Busy", false);
        });
        doAnswer(call -> { assertThat(active).isTrue(); return null; }).when(assignments).decline(commission, inspector, key);
        doAnswer(call -> { assertThat(active).isTrue(); return null; }).when(receipts).complete(inspector, key);
        decline.decline(commission, key, "Busy");
        var order = inOrder(receipts, assignments);
        order.verify(receipts).claim(inspector, key, commission, "Busy");
        order.verify(assignments).decline(commission, inspector, key);
        order.verify(receipts).complete(inspector, key);
        doReturn(new AssignmentDeclineReceipts.Receipt(commission, "Busy", true)).when(receipts).claim(inspector, key, commission, "Busy");
        decline.decline(commission, key, "Busy");
        verify(assignments, times(1)).decline(anyString(), anyString(), anyString());
        verify(receipts, times(1)).complete(anyString(), anyString());
    }

    @Test void inputValidationPrecedesAnyReceiptClaim() {
        authenticate();
        for (String reason : new String[]{null, "", "x".repeat(501)})
            assertThatThrownBy(() -> decline.decline(commission, key, reason)).hasMessage("VALIDATION_ERROR");
        assertThatThrownBy(() -> decline.decline("1-1-1-1-1", key, "Busy")).hasMessage("VALIDATION_ERROR");
        assertThatThrownBy(() -> decline.decline(commission, null, "Busy")).hasMessage("VALIDATION_ERROR");
        verifyNoInteractions(receipts, assignments);
    }

    @Test void changingTheBodyOrResourceCannotReplayAnotherSuccessfulRequest() {
        authenticate();
        for (var receipt : Set.of(new AssignmentDeclineReceipts.Receipt(commission, "Other", true),
                new AssignmentDeclineReceipts.Receipt(id(), "Busy", true))) {
            when(receipts.claim(inspector, key, commission, "Busy")).thenReturn(receipt);
            assertThatThrownBy(() -> decline.decline(commission, key, "Busy")).hasMessage("IDEMPOTENCY_KEY_REUSED");
        }
        verifyNoInteractions(assignments);
        verify(receipts, never()).complete(anyString(), anyString());
    }
    private void authenticate() { when(identity.current()).thenReturn(new Level2Identity.Actor(inspector, Set.of("INSPECTOR"))); }
    private static String id() { return UUID.randomUUID().toString(); }
}
