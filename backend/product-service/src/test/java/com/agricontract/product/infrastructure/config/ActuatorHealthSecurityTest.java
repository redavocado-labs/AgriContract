package com.agricontract.product.infrastructure.config;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The compose healthcheck calls /actuator/health with no gateway headers. @WebMvcTest does not load actuator, so a probe
 * controller stands at the same paths to exercise only the security rules.
 */
@WebMvcTest(controllers = ActuatorHealthSecurityTest.Probe.class)
@Import({SecurityConfig.class, ActuatorHealthSecurityTest.Probe.class})
@TestPropertySource(properties = {"gateway.internal-secret=gw-secret", "service.internal-secret=svc-secret"})
class ActuatorHealthSecurityTest {

    @Autowired
    private MockMvc mvc;

    @RestController
    static class Probe {
        @GetMapping({"/actuator/health", "/actuator/info", "/actuator/env"})
        String probe() {
            return "reached";
        }
    }

    @Test
    void healthAndInfoAnswerWithoutGatewayHeaders() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
        mvc.perform(get("/actuator/info")).andExpect(status().isOk());
    }

    @Test
    void otherActuatorPathsStayClosed() throws Exception {
        mvc.perform(get("/actuator/env"))
                .andExpect(result -> assertThat(result.getResponse().getStatus()).isIn(401, 403));
    }
}
