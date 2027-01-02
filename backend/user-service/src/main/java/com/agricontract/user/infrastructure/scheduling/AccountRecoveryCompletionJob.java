package com.agricontract.user.infrastructure.scheduling;

import com.agricontract.user.application.usecase.CompleteDueAccountRecoveriesUseCase;
import com.agricontract.user.application.usecase.PurgeRecoveryLeftoversUseCase;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

// Recoveries whose 2 business days ended without an objection, and expired recovery tickets (design §14, #876).
@Component
@ConditionalOnProperty(name = "user.account-recovery.completion.enabled", havingValue = "true", matchIfMissing = true)
@RequiredArgsConstructor
@Slf4j
public class AccountRecoveryCompletionJob {
    private final CompleteDueAccountRecoveriesUseCase completeDue;
    private final PurgeRecoveryLeftoversUseCase purgeLeftovers;

    @Scheduled(fixedDelayString = "${user.account-recovery.completion.interval-ms:60000}",
            initialDelayString = "${user.account-recovery.completion.initial-delay-ms:60000}")
    public void run() {
        int completed = completeDue.execute();
        if (completed > 0) {
            log.info("event=account_recovery_completion_run completed={}", completed);
        }
        purgeLeftovers.execute();
    }
}
