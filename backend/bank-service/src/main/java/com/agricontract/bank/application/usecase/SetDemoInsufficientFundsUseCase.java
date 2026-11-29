package com.agricontract.bank.application.usecase;

import com.agricontract.bank.application.port.DemoFundsSwitch;
import com.agricontract.bank.application.port.TransactionRunner;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * D122, bank design §3.6: the demo operator marks a user as out of money (every lock of theirs then fails with
 * INSUFFICIENT_BALANCE) or as topped up again. Only reachable when demo controls are enabled.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SetDemoInsufficientFundsUseCase {

    private final DemoFundsSwitch demoFunds;
    private final TransactionRunner transactions;

    public void execute(String userId, boolean insufficient) {
        transactions.inTransaction(() -> demoFunds.set(userId, insufficient));
        log.warn("event=bank_demo_funds_switch userId={} insufficient={}", userId, insufficient);
    }
}
