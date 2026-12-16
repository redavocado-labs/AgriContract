package com.agricontract.product.application.usecase;

import java.time.Duration;

public interface TimeOutGeoVerificationUseCase {

    /**
     * Moves every plot whose current geo check started more than {@code timeout} ago and is still PENDING to
     * UNVERIFIED (design §2.2.4, D127).
     *
     * @return number of plots moved
     */
    int markTimedOutUnverified(Duration timeout);
}
