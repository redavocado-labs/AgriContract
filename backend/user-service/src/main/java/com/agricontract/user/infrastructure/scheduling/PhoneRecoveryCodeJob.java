package com.agricontract.user.infrastructure.scheduling;

import com.agricontract.user.application.usecase.SendPhoneRecoveryCodesUseCase;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

// Texts the codes startPhoneRecovery asked for (design §14, D187). Every second: somebody is waiting for the SMS.
@Component
@ConditionalOnProperty(name = "user.account-recovery.phone-code.enabled", havingValue = "true", matchIfMissing = true)
@RequiredArgsConstructor
public class PhoneRecoveryCodeJob {
    private final SendPhoneRecoveryCodesUseCase sendCodes;

    @Scheduled(fixedDelayString = "${user.account-recovery.phone-code.interval-ms:1000}")
    public void run() {
        sendCodes.execute();
    }
}
