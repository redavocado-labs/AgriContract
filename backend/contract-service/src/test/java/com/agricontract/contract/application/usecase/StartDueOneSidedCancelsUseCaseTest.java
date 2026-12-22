package com.agricontract.contract.application.usecase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.agricontract.contract.application.port.TransactionRunner;
import com.agricontract.contract.application.service.ActivationRefundStarter;
import com.agricontract.contract.domain.model.Contract;
import com.agricontract.contract.domain.model.activation.ActivationRecovery;
import com.agricontract.contract.domain.model.vo.ContractId;
import com.agricontract.contract.domain.repository.ActivationCancelRequestRepository;
import com.agricontract.contract.domain.repository.ActivationRecoveryRepository;
import com.agricontract.contract.domain.repository.ContractRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

class StartDueOneSidedCancelsUseCaseTest {
    private final ActivationCancelRequestRepository requests = mock(ActivationCancelRequestRepository.class);
    private final ActivationRecoveryRepository recoveries = mock(ActivationRecoveryRepository.class);
    private final ContractRepository contracts = mock(ContractRepository.class);
    private final ActivationRefundStarter refundStarter = mock(ActivationRefundStarter.class);
    private final TransactionRunner transactions = new TransactionRunner() {
        @Override
        public <T> T inTransaction(Supplier<T> work) {
            return work.get();
        }

        @Override
        public void requireTransaction() {
        }
    };
    private final StartDueOneSidedCancelsUseCase useCase = new StartDueOneSidedCancelsUseCase(requests, recoveries,
            contracts, refundStarter, transactions, Clock.fixed(Instant.parse("2026-12-22T03:00:00Z"), ZoneOffset.UTC));

    /** #983: the due query orders by contract id, so a contract that always fails must not block the ones after. */
    @Test
    void aFailingContractDoesNotStopTheRestOfTheBatch() {
        when(requests.findContractsWithOneSidedCancelDue(any(), anyInt())).thenReturn(List.of("c-1", "c-2"));
        when(contracts.findByIdForUpdate(new ContractId("c-1"))).thenThrow(new IllegalStateException("broken row"));
        Contract second = mock(Contract.class);
        ActivationRecovery recovery = mock(ActivationRecovery.class);
        when(contracts.findByIdForUpdate(new ContractId("c-2"))).thenReturn(Optional.of(second));
        when(recoveries.findByContractId("c-2")).thenReturn(Optional.of(recovery));
        when(requests.findStanding("c-2")).thenReturn(List.of());
        when(refundStarter.startIfDue(eq(second), eq(recovery), any(), any())).thenReturn(true);

        assertThat(useCase.execute()).isEqualTo(1);
        verify(refundStarter).startIfDue(eq(second), eq(recovery), any(), any());
    }
}
