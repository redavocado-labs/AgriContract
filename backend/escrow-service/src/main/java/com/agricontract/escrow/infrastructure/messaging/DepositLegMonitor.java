package com.agricontract.escrow.infrastructure.messaging;

import com.agricontract.escrow.application.usecase.AlertStuckLegsUseCase;
import com.agricontract.escrow.domain.model.StuckLeg;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;

/** D68: looks for deposit legs the bank has not answered, one transaction per leg so one failure holds back no other. */
@Slf4j
@Component
public class DepositLegMonitor {

    private final AlertStuckLegsUseCase stuckLegs;
    private final TransactionTemplate transactionTemplate;
    private final Duration stuckAfter;

    public DepositLegMonitor(AlertStuckLegsUseCase stuckLegs, TransactionTemplate transactionTemplate,
                             @Value("${escrow.leg-monitor.stuck-after}") Duration stuckAfter) {
        this.stuckLegs = stuckLegs;
        this.transactionTemplate = transactionTemplate;
        this.stuckAfter = stuckAfter;
    }

    @Scheduled(fixedDelayString = "${escrow.leg-monitor.check-interval}")
    public void check() {
        for (StuckLeg leg : stuckLegs.stuckLegs(stuckAfter)) {
            try {
                transactionTemplate.executeWithoutResult(status -> stuckLegs.alert(leg, stuckAfter));
            } catch (RuntimeException e) {
                log.error("event=deposit_leg_monitor_error contractId={} legId={}: {}", leg.contractId(), leg.legId(),
                        e.getMessage(), e);
            }
        }
    }
}
