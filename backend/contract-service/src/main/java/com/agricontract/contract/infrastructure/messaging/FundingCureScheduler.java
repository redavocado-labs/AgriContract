package com.agricontract.contract.infrastructure.messaging;

import com.agricontract.contract.application.usecase.ExpireFundingCuresUseCase;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class FundingCureScheduler {
    private final ExpireFundingCuresUseCase expire;

    @Scheduled(fixedDelayString = "${contract.milestone.funding-cure-poll-ms:60000}")
    public void expireDueCures() {
        expire.execute();
    }
}
