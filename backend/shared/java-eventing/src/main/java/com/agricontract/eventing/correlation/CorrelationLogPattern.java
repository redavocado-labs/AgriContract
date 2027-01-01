package com.agricontract.eventing.correlation;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.env.EnvironmentPostProcessor;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

import java.util.Map;

/**
 * Fills the slot Boot's default log pattern keeps for a correlation id. Lowest precedence: a service that sets
 * logging.pattern.correlation itself wins.
 */
public class CorrelationLogPattern implements EnvironmentPostProcessor {

    static final String PATTERN = "[%X{" + CorrelationIds.MDC_KEY + ":-}] ";

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        environment.getPropertySources().addLast(new MapPropertySource("correlationLogPattern",
                Map.of("logging.pattern.correlation", PATTERN)));
    }
}
