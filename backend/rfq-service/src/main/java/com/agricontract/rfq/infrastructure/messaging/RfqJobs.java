package com.agricontract.rfq.infrastructure.messaging;

import com.agricontract.rfq.application.usecase.RunRfqJobs;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Closes RFQs past expiresAt (CLOSED/EXPIRED) and retries match runs that failed. */
@Component
@ConditionalOnProperty(name = "rfq.jobs.enabled", havingValue = "true", matchIfMissing = true)
public class RfqJobs {

    private static final Logger LOG = LoggerFactory.getLogger(RfqJobs.class);
    private static final int BATCH = 100;

    private final RunRfqJobs jobs;

    public RfqJobs(RunRfqJobs jobs) {
        this.jobs = jobs;
    }

    @Scheduled(fixedDelayString = "${rfq.jobs.expiry-interval:PT1M}", initialDelayString = "PT30S")
    public void expire() {
        try {
            int closed = jobs.expireDue(BATCH);
            if (closed > 0) {
                LOG.info("event=rfq_expired count={}", closed);
            }
        } catch (RuntimeException e) {
            LOG.warn("event=rfq_expiry_failed reason={}", e.getClass().getSimpleName());
        }
    }

    @Scheduled(fixedDelayString = "${rfq.jobs.rematch-interval:PT1M}", initialDelayString = "PT45S")
    public void rematch() {
        try {
            jobs.rematchStale(20);
        } catch (RuntimeException e) {
            LOG.warn("event=rfq_rematch_failed reason={}", e.getClass().getSimpleName());
        }
    }
}
