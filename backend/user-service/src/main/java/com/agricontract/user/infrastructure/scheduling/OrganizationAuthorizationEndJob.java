package com.agricontract.user.infrastructure.scheduling;

import com.agricontract.user.application.usecase.ProcessAuthorizationEndsUseCase;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

// Authorization letters: reminders 7 and 2 days before the end, EXPIRED after it (design §10.4, #837).
@Component
@ConditionalOnProperty(name = "user.organization-authorization-end.enabled", havingValue = "true",
        matchIfMissing = true)
@RequiredArgsConstructor
@Slf4j
public class OrganizationAuthorizationEndJob {
    private final ProcessAuthorizationEndsUseCase ends;

    @Scheduled(fixedDelayString = "${user.organization-authorization-end.interval-ms:3600000}",
            initialDelayString = "${user.organization-authorization-end.initial-delay-ms:60000}")
    public void run() {
        int handled = ends.execute();
        if (handled > 0) {
            log.info("event=organization_authorization_end_run handled={}", handled);
        }
    }
}
