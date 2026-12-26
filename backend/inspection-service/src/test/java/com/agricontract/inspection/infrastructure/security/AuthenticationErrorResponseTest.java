package com.agricontract.inspection.infrastructure.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import static org.assertj.core.api.Assertions.*;

class AuthenticationErrorResponseTest {
    @AfterEach void clear() { SecurityContextHolder.clearContext(); }

    @Test void bothFiltersReturnEnvelopeWithoutCallingChain() throws Exception {
        for (var filter : java.util.List.of(new GatewayAuthenticationFilter("secret"),
                new InternalServiceAuthenticationFilter("secret"))) {
            var request = new MockHttpServletRequest("GET", "/private");
            request.addHeader("X-Correlation-Id", "trace-123");
            var response = new MockHttpServletResponse();
            filter.doFilter(request, response, (req, res) -> fail("Unauthorized request reached application"));
            var json = new ObjectMapper().readTree(response.getContentAsByteArray());
            assertThat(response.getStatus()).isEqualTo(401);
            assertThat(response.getContentType()).startsWith("application/json");
            assertThat(json.path("code").asText()).isEqualTo("UNAUTHORIZED");
            assertThat(json.path("status").asInt()).isEqualTo(401);
            assertThat(json.path("path").asText()).isEqualTo("/private");
            assertThat(json.path("traceId").asText()).isEqualTo("trace-123");
            assertThat(json.path("timestamp").asText()).isNotBlank();
        }
    }

    @Test void unknownRoleNeverCreatesAuthenticatedPrincipal() throws Exception {
        var request = new MockHttpServletRequest("GET", "/private");
        request.addHeader("X-Gateway-Secret", "secret");
        request.addHeader("X-User-Id", "actor");
        request.addHeader("X-User-Role", "UNKNOWN");
        var response = new MockHttpServletResponse();
        new GatewayAuthenticationFilter("secret").doFilter(request, response,
                (req, res) -> fail("Unknown role reached application"));
        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(new ObjectMapper().readTree(response.getContentAsByteArray()).path("code").asText())
                .isEqualTo("FORBIDDEN");
        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
    }
}
