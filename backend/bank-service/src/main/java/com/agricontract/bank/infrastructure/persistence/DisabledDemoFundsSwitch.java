package com.agricontract.bank.infrastructure.persistence;

import com.agricontract.bank.application.port.DemoFundsSwitch;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Outside the demo profile no user is ever short of money and nothing can turn the switch on (D122). */
@Component
@ConditionalOnProperty(prefix = "bank.demo-controls", name = "enabled", havingValue = "false", matchIfMissing = true)
public class DisabledDemoFundsSwitch implements DemoFundsSwitch {

    @Override
    public boolean isInsufficient(String userId) {
        return false;
    }

    @Override
    public void set(String userId, boolean insufficient) {
        throw new IllegalStateException("Demo controls are disabled");
    }
}
