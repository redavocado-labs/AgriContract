package com.agricontract.user.infrastructure.scheduling;

import com.agricontract.user.application.usecase.PurgeUnverifiedAccountsUseCase;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

// Runs the D59 purge every few minutes. A run that finds nothing due makes one Keycloak query and stops. #993: one
// replica at a time (ShedLock). Deletes were already safe to repeat (row lock on the profile, 404 = already gone); the
// lock saves the repeated Keycloak list and role-mapping calls. lockAtLeastFor keeps a replica whose schedule fires a
// moment later from running the same pass again; lockAtMostFor frees the lock if the holder dies mid-run.
@Component
@ConditionalOnProperty(name = "user.unverified-account.purge.enabled", havingValue = "true", matchIfMissing = true)
@RequiredArgsConstructor
@Slf4j
public class UnverifiedAccountPurgeJob {
    private final PurgeUnverifiedAccountsUseCase purge;

    @Scheduled(fixedDelayString = "${user.unverified-account.purge.interval-ms:300000}",
            initialDelayString = "${user.unverified-account.purge.interval-ms:300000}")
    @SchedulerLock(name = "unverified-account-purge",
            lockAtMostFor = "${user.unverified-account.purge.lock-at-most-for:PT10M}",
            lockAtLeastFor = "${user.unverified-account.purge.lock-at-least-for:PT30S}")
    public void run() {
        int deleted = purge.execute();
        if (deleted > 0) {
            log.info("event=unverified_account_purge_run deleted={}", deleted);
        }
    }
}
