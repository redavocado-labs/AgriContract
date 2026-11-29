package com.agricontract.contract.infrastructure.messaging;

import com.agricontract.contract.application.usecase.ApplyForceMajeureDecisionsUseCase;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** D127: applies final force majeure decisions a funding lock in flight held back. */
@Slf4j
@Component
@RequiredArgsConstructor
public class ForceMajeureApplyScheduler {
    private final ApplyForceMajeureDecisionsUseCase apply;

    @Scheduled(fixedDelayString = "${contract.breach.force-majeure-apply-poll-interval:PT5M}")
    public void poll() {
        try {
            int applied = apply.execute();
            if (applied > 0) {
                log.info("event=force_majeure_decisions_applied count={}", applied);
            }
        } catch (RuntimeException e) {
            log.error("event=force_majeure_apply_poll_failed reason={}", e.getMessage(), e);
        }
    }
}
