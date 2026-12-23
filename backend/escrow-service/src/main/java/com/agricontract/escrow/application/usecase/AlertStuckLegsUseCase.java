package com.agricontract.escrow.application.usecase;

import com.agricontract.escrow.application.port.OperatorAlertPublisher;
import com.agricontract.escrow.domain.model.DepositLeg;
import com.agricontract.escrow.domain.model.StuckLeg;
import com.agricontract.escrow.domain.repository.DepositLegRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * D68: a deposit leg whose bank command got no answer for too long is reported to OPERATOR once per wait
 * (notification.escrow_leg_alert_requested STUCK). Nothing is resent and no state changes: the bank refuses to answer
 * a replay mismatch on purpose, so only a person may decide. Checked again under the contract row lock the results
 * take, so a leg whose result just arrived is not reported.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AlertStuckLegsUseCase {

    private static final int BATCH = 100;

    private final DepositLegRepository legs;
    private final OperatorAlertPublisher alerts;
    private final Clock clock;

    public List<StuckLeg> stuckLegs(Duration stuckAfter) {
        return legs.findStuck(clock.instant().minus(stuckAfter), BATCH);
    }

    /** One leg, in the caller's transaction: the mark on the leg and the alert commit together. */
    public boolean alert(StuckLeg stuck, Duration stuckAfter) {
        Instant now = clock.instant();
        DepositLeg leg = legs.findByContractIdForUpdate(stuck.contractId()).stream()
                .filter(l -> l.getLegId().equals(stuck.legId())).findFirst().orElse(null);
        if (leg == null || !leg.isStuck(now.minus(stuckAfter))) {
            return false;
        }
        leg.stuckAlerted(now);
        legs.update(leg);
        alerts.depositLeg(leg, OperatorAlertPublisher.DepositLegStage.STUCK, leg.bankCommandInFlight(),
                leg.getWaitingSince(), leg.getContractId(), null);
        log.warn("event=deposit_leg_stuck contractId={} leg={} status={} since={} sourceEventId={}",
                leg.getContractId(), leg.getParty(), leg.getStatus(), leg.getWaitingSince(),
                leg.bankCommandInFlight());
        return true;
    }
}
