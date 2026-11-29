package com.agricontract.bank.infrastructure.web;

import com.agricontract.bank.application.port.DemoFundsSwitch;
import com.agricontract.bank.application.usecase.SetDemoInsufficientFundsUseCase;
import com.agricontract.bank.infrastructure.persistence.DisabledDemoFundsSwitch;
import com.agricontract.bank.infrastructure.persistence.JdbcDemoFundsSwitch;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Clock;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

/** D122: the demo switch and its endpoint exist only when bank.demo-controls.enabled=true. */
class DemoControlsWiringTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withBean(JdbcTemplate.class, () -> mock(JdbcTemplate.class))
            .withBean(Clock.class, Clock::systemUTC)
            .withBean(ObjectMapper.class, ObjectMapper::new)
            .withBean(SetDemoInsufficientFundsUseCase.class, () -> mock(SetDemoInsufficientFundsUseCase.class))
            .withUserConfiguration(JdbcDemoFundsSwitch.class, DisabledDemoFundsSwitch.class, DemoFundsController.class);

    @Test
    void offByDefaultNoEndpointAndNobodyIsShortOfMoney() {
        runner.run(context -> {
            assertThat(context).doesNotHaveBean(DemoFundsController.class);
            assertThat(context).doesNotHaveBean(JdbcDemoFundsSwitch.class);
            DemoFundsSwitch demoFunds = context.getBean(DemoFundsSwitch.class);
            assertThat(demoFunds).isInstanceOf(DisabledDemoFundsSwitch.class);
            assertThat(demoFunds.isInsufficient("any-user")).isFalse();
            assertThatThrownBy(() -> demoFunds.set("any-user", true)).isInstanceOf(IllegalStateException.class);
        });
    }

    @Test
    void explicitlyOffIsTheSameAsMissing() {
        runner.withPropertyValues("bank.demo-controls.enabled=false").run(context -> {
            assertThat(context).doesNotHaveBean(DemoFundsController.class);
            assertThat(context.getBean(DemoFundsSwitch.class)).isInstanceOf(DisabledDemoFundsSwitch.class);
        });
    }

    @Test
    void onWiresTheJdbcSwitchAndTheEndpoint() {
        runner.withPropertyValues("bank.demo-controls.enabled=true").run(context -> {
            assertThat(context).hasSingleBean(DemoFundsController.class);
            assertThat(context.getBean(DemoFundsSwitch.class)).isInstanceOf(JdbcDemoFundsSwitch.class);
            assertThat(context).doesNotHaveBean(DisabledDemoFundsSwitch.class);
        });
    }
}
