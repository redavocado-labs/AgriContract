package com.agricontract.reputation.application;

import com.agricontract.reputation.application.dto.ProcessLockoutCommand;
import com.agricontract.reputation.application.exception.ImmutableFactConflictException;
import com.agricontract.reputation.application.port.RemedyDeliveryReceipts;
import com.agricontract.reputation.application.port.TransactionRunner;
import com.agricontract.reputation.application.usecase.ProcessLockoutUseCase;
import com.agricontract.reputation.application.usecase.ProcessRemedyDelivery;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class ProcessRemedyDeliveryTest {
    private final AtomicBoolean active = new AtomicBoolean();
    private final TransactionRunner transactions = new TransactionRunner() {
        public <T> T inRepeatableReadOnlyTransaction(Supplier<T> work) { throw new AssertionError(); }
        public <T> T inTransaction(Supplier<T> work) {
            assertThat(active.getAndSet(true)).isFalse();
            try { return work.get(); } finally { active.set(false); }
        }
    };
    private final RemedyDeliveryReceipts receipts = mock(RemedyDeliveryReceipts.class);
    private final ProcessLockoutUseCase lockout = mock(ProcessLockoutUseCase.class);
    private final ProcessRemedyDelivery delivery = new ProcessRemedyDelivery(transactions, receipts, lockout);
    private final ProcessLockoutCommand command = mock(ProcessLockoutCommand.class);

    @Test void receiptAndDecisionRunInTheSameTransactionAndFailuresEscape() {
        UUID event = UUID.randomUUID();
        when(command.sourceEventId()).thenReturn(event);
        when(receipts.claim(event, "delivery")).thenAnswer(call -> {
            assertThat(active).isTrue();
            return true;
        });
        when(lockout.execute(command, "decision")).thenAnswer(call -> {
            assertThat(active).isTrue();
            throw new IllegalStateException("outbox unavailable");
        });
        assertThatThrownBy(() -> delivery.execute(command, "delivery", "decision"))
                .isInstanceOf(IllegalStateException.class).hasMessage("outbox unavailable");
        assertThat(active).isFalse();
        var order = inOrder(receipts, lockout);
        order.verify(receipts).claim(event, "delivery");
        order.verify(lockout).execute(command, "decision");
    }

    @Test void duplicateIsSkippedAndConflictingDeliveryEscapesWithoutProcessing() {
        UUID event = UUID.randomUUID();
        when(command.sourceEventId()).thenReturn(event);
        delivery.execute(command, "same", "decision");
        when(receipts.claim(event, "changed")).thenThrow(new ImmutableFactConflictException());
        assertThatThrownBy(() -> delivery.execute(command, "changed", "decision"))
                .isInstanceOf(ImmutableFactConflictException.class);
        verifyNoInteractions(lockout);
        assertThat(active).isFalse();
    }
}
