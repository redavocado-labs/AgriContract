package com.agricontract.eventing.correlation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.Collections;
import java.util.concurrent.atomic.AtomicReference;

class CorrelationIdFilterTest {
    private static final String ID = "0b7e3b7a-1c1e-4c5e-9f0a-3d2b1a0c9e8f";

    private final CorrelationIdFilter filter = new CorrelationIdFilter();
    private final AtomicReference<String> logged = new AtomicReference<>();
    private final AtomicReference<HttpServletRequest> seen = new AtomicReference<>();
    private final FilterChain chain = (request, response) -> {
        logged.set(CorrelationIds.current().orElse(null));
        seen.set((HttpServletRequest) request);
    };

    @AfterEach
    void clear() {
        MDC.clear();
    }

    @Test
    void theGatewaysIdIsLogged_andTheThreadKeepsNothing() throws Exception {
        filter.doFilter(request(ID), new MockHttpServletResponse(), chain);

        assertThat(logged).hasValue(ID);
        assertThat(CorrelationIds.current()).as("the next request on this thread starts clean").isEmpty();
    }

    @Test
    void aFailedRequestLeavesNothingBehindEither() {
        assertThatThrownBy(() -> filter.doFilter(request(ID), new MockHttpServletResponse(), (request, response) -> {
            throw new ServletException("boom");
        })).isInstanceOf(ServletException.class);

        assertThat(CorrelationIds.current()).isEmpty();
    }

    @Test
    void aMissingOrUnsafeHeaderIsReplacedByANewId_thatTheServiceAlsoSeesAsTheHeader() throws Exception {
        for (String header : new String[] {null, "", "x\nforged log line", "1-1-1-1-1"}) {
            filter.doFilter(request(header), new MockHttpServletResponse(), chain);

            assertThat(CorrelationIds.isValid(logged.get())).isTrue();
            assertThat(seen.get().getHeader("x-correlation-id")).isEqualTo(logged.get());
            assertThat(Collections.list(seen.get().getHeaders(CorrelationIds.HEADER))).containsExactly(logged.get());
            assertThat(Collections.list(seen.get().getHeaderNames())).containsOnlyOnce(CorrelationIds.HEADER);
        }
    }

    private static MockHttpServletRequest request(String header) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/v1/contracts");
        if (header != null) {
            request.addHeader(CorrelationIds.HEADER, header);
        }
        return request;
    }
}
