package com.agricontract.product.infrastructure.scheduling;

import com.agricontract.product.application.usecase.TimeOutGeoVerificationUseCase;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;

// Runs the geo check timeout (design §2.2.4) on a schedule; the rule lives in TimeOutGeoVerificationUseCase.
@Component
@RequiredArgsConstructor
public class GeoVerificationTimeoutJob {

    private final TimeOutGeoVerificationUseCase timeOutGeoVerificationUseCase;

    @Value("${plot.geo-verification-timeout-hours:6}")
    private long timeoutHours;

    @Scheduled(fixedDelayString = "${plot.geo-verification-timeout-check-ms:600000}")
    public void markTimedOutPlotsUnverified() {
        timeOutGeoVerificationUseCase.markTimedOutUnverified(Duration.ofHours(timeoutHours));
    }
}
