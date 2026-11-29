package com.agricontract.inspection.application.usecase;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;
import com.agricontract.calendar.VietnamBusinessDays;
import com.agricontract.inspection.Level2Fixtures;
import com.agricontract.inspection.application.usecase.InitiateLevel2Inspection.*;
import java.time.LocalDate;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class InitiateLevel2InspectionTest {
    private final Commissions repository = mock(Commissions.class);
    private final Events events = mock(Events.class);
    private final OrganizationDirectory directory = mock(OrganizationDirectory.class);
    private final VerifiedEmails emails = mock(VerifiedEmails.class);
    private final VietnamBusinessDays calendar = new VietnamBusinessDays(Set.of(LocalDate.parse("2026-11-23")));
    private InitiateLevel2Inspection service() {
        return new InitiateLevel2Inspection(emails, directory, repository, events,
                start -> calendar.deadline(start, 10), "intake@example.org", new com.agricontract.inspection.testsupport.DirectTransactionRunner());
    }
    @Test void preservesCommandIdentitiesAndUsesTenVietnamBusinessDays() {
        var request = Level2Fixtures.request();
        when(directory.commissionContact(request.org())).thenReturn("org@example.org");
        when(emails.get(request.buyerId())).thenReturn("buyer@example.org");
        when(emails.get(request.sellerId())).thenReturn("seller@example.org");
        when(repository.insertIfAbsent(any())).thenReturn(true);
        service().requested(request);
        var c = ArgumentCaptor.forClass(Commission.class);
        verify(repository).insertIfAbsent(c.capture());
        assertThat(c.getValue().request()).isEqualTo(request);
        assertThat(c.getValue().reportDueAt()).isEqualTo("2026-12-07T16:59:59.999Z");
        verify(events).append(eq(c.getValue()), eq(java.util.List.of(new Recipient(null,"org@example.org","INSPECTOR"),
                new Recipient(request.buyerId(),"buyer@example.org","BUYER"), new Recipient(request.sellerId(),"seller@example.org","SELLER"))), eq("intake@example.org"));
    }
    @Test void openMilestoneIsNoOpWithoutDependencyLookups() {
        when(repository.hasOpen(any(),any())).thenReturn(true);
        service().requested(Level2Fixtures.request());
        verifyNoInteractions(directory, emails, events);
        verify(repository, never()).insertIfAbsent(any());
    }
    @Test void concurrentLoserDoesNotPublishEvents() {
        when(directory.commissionContact(any())).thenReturn("org@example.org");
        when(emails.get(any())).thenReturn("party@example.org");
        service().requested(Level2Fixtures.request());
        verify(repository).insertIfAbsent(any()); verifyNoInteractions(events);
    }
    @Test void malformedAuthoritativeEmailFailsClosed() {
        when(directory.commissionContact(any())).thenReturn("invalid");
        assertThatThrownBy(() -> service().requested(Level2Fixtures.request())).isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(events); verify(repository, never()).insertIfAbsent(any());
    }
}
