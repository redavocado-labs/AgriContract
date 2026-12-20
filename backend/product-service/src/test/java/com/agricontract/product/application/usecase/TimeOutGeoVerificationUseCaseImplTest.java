package com.agricontract.product.application.usecase;

import com.agricontract.product.domain.repository.PlotRegistryRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TimeOutGeoVerificationUseCaseImplTest {

    private static final Instant NOW = Instant.parse("2026-12-16T10:00:00Z");

    @Mock private PlotRegistryRepository plotRegistryRepository;

    @Test
    void markTimedOutUnverified_movesPlotsWhoseCheckStartedBeforeNowMinusTimeout() {
        TimeOutGeoVerificationUseCase useCase =
                new TimeOutGeoVerificationUseCaseImpl(plotRegistryRepository, Clock.fixed(NOW, ZoneOffset.UTC));
        when(plotRegistryRepository.markUnverifiedGeoCheckStartedBefore(Instant.parse("2026-12-16T04:00:00Z"), NOW))
                .thenReturn(3);

        int moved = useCase.markTimedOutUnverified(Duration.ofHours(6));

        assertThat(moved).isEqualTo(3);
        verify(plotRegistryRepository).markUnverifiedGeoCheckStartedBefore(Instant.parse("2026-12-16T04:00:00Z"), NOW);
    }
}
