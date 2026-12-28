package com.agricontract.inspection;

import com.agricontract.inspection.application.port.*;
import com.agricontract.inspection.application.usecase.ManageLevel15Assignments;
import com.agricontract.inspection.domain.model.*;
import com.agricontract.inspection.domain.repository.AssignmentLifecycleRepository;
import com.agricontract.calendar.VietnamBusinessDays;
import java.time.*;
import java.util.*;
import java.util.random.RandomGenerator;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import static org.mockito.Mockito.*;

class AssignmentBatchTest {
    private final AssignmentLifecycleRepository assignments = mock(AssignmentLifecycleRepository.class);
    private final AssignmentWaitingRepository waiting = mock(AssignmentWaitingRepository.class);
    private final Instant now = Instant.parse("2026-12-01T00:00:00Z");
    private final ManageLevel15Assignments lifecycle = spy(new ManageLevel15Assignments(assignments,
            mock(com.agricontract.inspection.domain.repository.Level15ReportRepository.class),
            mock(InspectorEligibilityPort.class), mock(VietnamBusinessDays.class), mock(RandomGenerator.class),
            mock(AssignmentAlerts.class), Clock.fixed(now, ZoneOffset.UTC), mock(TransactionRunner.class), waiting, Duration.ofHours(1), mock(InspectionSnapshots.class)));

    @Test void waitingScanAdvancesPastFailedRowsAcrossFullPagesAndRetriesNextPass() {
        var page = IntStream.range(0, 100).mapToObj(i -> new WaitingAssignment.Key("contract", "m" + i)).toList();
        var last = new WaitingAssignment.Key("contract", "last");
        when(waiting.pendingAfter(null, 100)).thenReturn(page);
        when(waiting.pendingAfter(page.getLast(), 100)).thenReturn(List.of(last));
        doNothing().when(lifecycle).retryWaiting(any());
        doThrow(new IllegalStateException("rollback")).doNothing().when(lifecycle).retryWaiting(page.getFirst());
        lifecycle.retryPending();
        lifecycle.retryPending();
        for (var key : page) verify(lifecycle, times(2)).retryWaiting(key);
        verify(lifecycle, times(2)).retryWaiting(last);
        verify(waiting, times(2)).pendingAfter(page.getLast(), 100);
        verifyNoInteractions(assignments);
    }

    @Test void timeoutScanKeepsTheHundredRowLimitAndContinuesAfterFailure() {
        var a = new TimedAssignment("a", "c", "m", "i", now, null, 2, now, null, "contract-service", now);
        var b = new TimedAssignment("b", "c", "n", "i", now, null, 2, now, null, "contract-service", now);
        when(assignments.overdue(now, 100)).thenReturn(List.of(a, b));
        doThrow(new IllegalStateException("rollback")).when(lifecycle).timeout("a");
        doNothing().when(lifecycle).timeout("b");
        lifecycle.timeoutOverdue();
        verify(lifecycle).timeout("a");
        verify(lifecycle).timeout("b");
        verify(assignments).overdue(now, 100);
    }
}
