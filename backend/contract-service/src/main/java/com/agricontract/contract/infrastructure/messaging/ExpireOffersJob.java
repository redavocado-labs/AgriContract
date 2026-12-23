package com.agricontract.contract.infrastructure.messaging;

import com.agricontract.contract.application.usecase.ExpireOffersUseCase;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** D139: polls for offers past offerExpiresAt. One failing offer does not stop the next. */
@Slf4j
@Component
@RequiredArgsConstructor
public class ExpireOffersJob {
    private final ExpireOffersUseCase expire;

    @Scheduled(fixedDelayString = "${contract.offer.expiry-poll-interval:PT5M}")
    public void poll() {
        try {
            int handled = expire.execute();
            if (handled > 0) {
                log.info("event=offers_expired count={}", handled);
            }
        } catch (RuntimeException e) {
            log.error("event=offer_expiry_poll_failed reason={}", e.getMessage(), e);
        }
    }
}
