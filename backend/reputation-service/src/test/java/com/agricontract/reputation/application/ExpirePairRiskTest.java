package com.agricontract.reputation.application;

import com.agricontract.reputation.application.dto.PairId;
import com.agricontract.reputation.application.port.PairRiskStore;
import com.agricontract.reputation.application.port.PairRiskStore.*;
import com.agricontract.reputation.application.usecase.ExpirePairRisk;
import com.agricontract.reputation.application.usecase.ManagePairRisk;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class ExpirePairRiskTest {
    @Test void failureAdvancesCursorAndNextPassRetriesWithOneCutoffAndCorrelationPerPass() {
        var pairs = mock(PairRiskStore.class);
        var risk = mock(ManagePairRisk.class);
        Instant cutoff = Instant.parse("2026-12-01T00:00:00Z");
        var first = new DuePair(new PairId(UUID.randomUUID(), UUID.randomUUID()), cutoff);
        var second = new DuePair(new PairId(UUID.randomUUID(), UUID.randomUUID()), cutoff);
        when(pairs.findDue(cutoff, null, 1)).thenReturn(List.of(first));
        when(pairs.findDue(cutoff, first, 1)).thenReturn(List.of(second));
        when(pairs.findDue(cutoff, second, 1)).thenReturn(List.of());
        doThrow(new IllegalStateException("rollback")).doNothing().when(risk).expire(eq(first.pair()), eq(cutoff), anyString());
        var expiry = new ExpirePairRisk(pairs, risk, Clock.fixed(cutoff, ZoneOffset.UTC));
        expiry.execute(1);
        expiry.execute(1);
        var correlation = ArgumentCaptor.forClass(String.class);
        verify(risk, times(2)).expire(eq(first.pair()), eq(cutoff), correlation.capture());
        verify(risk).expire(second.pair(), cutoff, correlation.getAllValues().getFirst());
        verify(risk).expire(second.pair(), cutoff, correlation.getAllValues().getLast());
        assertThat(correlation.getAllValues()).doesNotHaveDuplicates();
        verify(pairs, times(2)).findDue(cutoff, second, 1);
    }
}
