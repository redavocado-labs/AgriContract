package com.agricontract.product.application.usecase;

import com.agricontract.product.domain.repository.PlotRegistryRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;

/**
 * Geo check timeout (design §2.2.4): a plot still PENDING after the timeout becomes UNVERIFIED ("not known", not
 * "risky") and can then back a listing. A plot the forest-baseline check could not answer (outside the loaded coverage)
 * leaves PENDING this way. The timeout counts from when the current check started (D127), not from the import, so a
 * plot the forest baseline loader sent back to PENDING gets the full time again.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TimeOutGeoVerificationUseCaseImpl implements TimeOutGeoVerificationUseCase {

    private final PlotRegistryRepository plotRegistryRepository;
    private final Clock clock;

    @Override
    public int markTimedOutUnverified(Duration timeout) {
        int moved = plotRegistryRepository.markUnverifiedGeoCheckStartedBefore(clock.instant().minus(timeout));
        if (moved > 0) {
            log.info("Geo verification timed out for {} plot(s): PENDING -> UNVERIFIED", moved);
        }
        return moved;
    }
}
