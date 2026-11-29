package com.agricontract.bank.infrastructure.scheduling;

import com.agricontract.bank.application.usecase.FindNegativeLedgerPoolsUseCase;
import com.agricontract.bank.domain.model.NegativeLedgerPool;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(prefix = "bank.negative-pool-check", name = "enabled", havingValue = "true",
        matchIfMissing = true)
@RequiredArgsConstructor
@Slf4j
public class NegativeLedgerPoolCheck {

    private final FindNegativeLedgerPoolsUseCase findNegativePools;

    @Scheduled(cron = "${bank.negative-pool-check.cron}", zone = "UTC")
    public void check() {
        for (NegativeLedgerPool pool : findNegativePools.execute()) {
            log.error("event=ledger_negative_pool contractId={} fundType={} milestoneId={} balance={}",
                    pool.contractId(), pool.fundType(), pool.milestoneId(), pool.balance().toPlainString());
        }
    }
}
