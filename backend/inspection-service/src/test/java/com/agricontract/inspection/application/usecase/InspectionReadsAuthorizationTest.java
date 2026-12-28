package com.agricontract.inspection.application.usecase;

import com.agricontract.inspection.application.exception.Level2OperationException;
import com.agricontract.inspection.application.port.*;
import com.agricontract.inspection.testsupport.DirectTransactionRunner;
import java.time.Clock;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class InspectionReadsAuthorizationTest {
    private final Level2Identity identity = mock(Level2Identity.class);
    private final InspectorReportQuery reports = mock(InspectorReportQuery.class);
    private final StaffAssignmentQuery assignments = mock(StaffAssignmentQuery.class);
    private final InspectorEligibilityPort profiles = mock(InspectorEligibilityPort.class);
    private final ReadMyInspectionReport own = new ReadMyInspectionReport(identity, reports, new DirectTransactionRunner());
    private final ListStaffInspectionAssignments staff = new ListStaffInspectionAssignments(identity, assignments, profiles,
            new DirectTransactionRunner(), Clock.systemUTC());

    @Test void missingIdentityIsRejectedByBothUseCases() {
        assertThatThrownBy(() -> own.read(UUID.randomUUID().toString())).isInstanceOf(Level2OperationException.class).hasMessage("UNAUTHORIZED");
        assertThatThrownBy(() -> staff.list(null, 0, 20)).isInstanceOf(Level2OperationException.class).hasMessage("UNAUTHORIZED");
        verifyNoInteractions(reports, assignments, profiles);
    }

    @Test void rolesAreCheckedInApplicationEvenWithoutHttpSecurity() {
        for (String role : Set.of("BUYER", "SELLER", "ADMIN", "ARBITRATOR", "OPERATOR")) {
            when(identity.current()).thenReturn(new Level2Identity.Actor(UUID.randomUUID().toString(), Set.of(role)));
            assertThatThrownBy(() -> own.read(UUID.randomUUID().toString())).hasMessage("FORBIDDEN");
        }
        for (String role : Set.of("BUYER", "SELLER", "ADMIN", "ARBITRATOR", "INSPECTOR")) {
            when(identity.current()).thenReturn(new Level2Identity.Actor(UUID.randomUUID().toString(), Set.of(role)));
            assertThatThrownBy(() -> staff.list(null, 0, 20)).hasMessage("FORBIDDEN");
        }
        verifyNoInteractions(reports, assignments, profiles);
    }
}
