package com.agricontract.contract.application.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.agricontract.calendar.VietnamBusinessDays;
import com.agricontract.contract.application.port.TransactionRunner;
import com.agricontract.contract.application.service.MilestoneCleanSettlement;
import com.agricontract.contract.domain.repository.ContractRepository;
import com.agricontract.contract.domain.repository.MilestoneRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class AutoConfirmMilestonesUseCaseTest {
    private final MilestoneRepository milestones = mock(MilestoneRepository.class);
    private final TransactionRunner transactions = new TransactionRunner() {
        @Override
        public <T> T inTransaction(Supplier<T> work) {
            return work.get();
        }

        @Override
        public void requireTransaction() {
        }
    };
    private final AutoConfirmMilestonesUseCase useCase = new AutoConfirmMilestonesUseCase(milestones,
            mock(ContractRepository.class), mock(MilestoneCleanSettlement.class), mock(VietnamBusinessDays.class),
            transactions, Clock.fixed(Instant.parse("2026-12-22T03:00:00Z"), ZoneOffset.UTC));

    /** #992: a full page of skipped milestones (not due, inspection pending) must not hide the ones after it. */
    @Test
    void walksPastAFullPageOfSkippedMilestones() {
        List<String> firstPage = IntStream.range(0, 100).mapToObj(i -> String.format("m-%03d", i)).toList();
        when(milestones.findIdsBuyerReceivedOfActiveContracts("", 100)).thenReturn(firstPage);
        when(milestones.findIdsBuyerReceivedOfActiveContracts("m-099", 100)).thenReturn(List.of("m-100"));

        assertThat(useCase.execute()).isZero();

        verify(milestones).findIdsBuyerReceivedOfActiveContracts("m-099", 100);
        verify(milestones).findContractIdOf("m-100");
        verify(milestones, times(2)).findIdsBuyerReceivedOfActiveContracts(anyString(), anyInt());
    }
}
