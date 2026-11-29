package com.agricontract.contract.infrastructure.messaging;

import com.agricontract.contract.application.usecase.ExpireReplacementDraftsUseCase;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** D128: polls for replacement proposals past expiresAt. One failing draft does not stop the next. */
@Slf4j
@Component
@RequiredArgsConstructor
public class ReplacementDraftExpiryScheduler {
    private final ExpireReplacementDraftsUseCase expire;

    @Scheduled(fixedDelayString = "${contract.replacement.expiry-poll-interval:PT5M}")
    public void poll() {
        try {
            int handled = expire.execute();
            if (handled > 0) {
                log.info("event=replacement_drafts_expired count={}", handled);
            }
        } catch (RuntimeException e) {
            log.error("event=replacement_draft_poll_failed reason={}", e.getMessage(), e);
        }
    }
}
