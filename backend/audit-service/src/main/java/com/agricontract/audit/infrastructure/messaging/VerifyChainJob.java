package com.agricontract.audit.infrastructure.messaging;

import com.agricontract.audit.application.usecase.RunScheduledChainVerificationUseCase;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class VerifyChainJob {

    private final RunScheduledChainVerificationUseCase verification;

    @Scheduled(cron = "${audit.verify.cron}", zone = "Asia/Ho_Chi_Minh")
    public void verify() {
        verification.execute();
    }
}
