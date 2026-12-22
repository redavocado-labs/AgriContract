package com.agricontract.product.infrastructure.config;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.assertj.core.api.Assertions.assertThat;

/** #993: the checks user-service's filter already had: blank secret, repeated headers, OPERATOR+ARBITRATOR. */
class HeaderAuthenticationFilterTest {

    private static final String GATEWAY_SECRET = "gw-secret";
    private static final String SERVICE_SECRET = "svc-secret";

    @AfterEach
    void clearContext() {
        SecurityContextHolder.clearContext();
    }

    private static MockHttpServletRequest viaGateway(String path) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", path);
        request.addHeader("X-Gateway-Secret", GATEWAY_SECRET);
        return request;
    }

    private static Run run(HeaderAuthenticationFilter filter, MockHttpServletRequest request) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();
        filter.doFilter(request, response, chain);
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return new Run(response, chain.getRequest() != null, auth);
    }

    private record Run(MockHttpServletResponse response, boolean passed, Authentication auth) {
    }

    @Test
    void gatewayCall_withOneUserAndRole_isAuthenticated() throws Exception {
        MockHttpServletRequest request = viaGateway("/api/v1/listings/seller");
        request.addHeader("X-User-Id", "seller-1");
        request.addHeader("X-User-Role", "SELLER");

        Run run = run(new HeaderAuthenticationFilter(GATEWAY_SECRET, SERVICE_SECRET), request);

        assertThat(run.passed()).isTrue();
        assertThat(run.auth().getName()).isEqualTo("seller-1");
        assertThat(run.auth().getAuthorities()).extracting(GrantedAuthority::getAuthority).containsExactly("ROLE_SELLER");
    }

    @Test
    void repeatedIdentityHeader_isForbidden() throws Exception {
        for (String header : new String[] {"X-User-Id", "X-User-Role"}) {
            MockHttpServletRequest request = viaGateway("/api/v1/listings/seller");
            request.addHeader("X-User-Id", "seller-1");
            request.addHeader("X-User-Role", "SELLER");
            request.addHeader(header, "other");

            Run run = run(new HeaderAuthenticationFilter(GATEWAY_SECRET, SERVICE_SECRET), request);

            assertThat(run.passed()).as(header).isFalse();
            assertThat(run.response().getStatus()).isEqualTo(403);
            assertThat(run.response().getContentAsString()).contains("\"code\":\"FORBIDDEN\"");
        }
    }

    @Test
    void operatorAndArbitratorTogether_isForbidden() throws Exception {
        MockHttpServletRequest request = viaGateway("/api/v1/admin/categories");
        request.addHeader("X-User-Id", "staff-1");
        request.addHeader("X-User-Role", "OPERATOR, arbitrator");

        Run run = run(new HeaderAuthenticationFilter(GATEWAY_SECRET, SERVICE_SECRET), request);

        assertThat(run.passed()).isFalse();
        assertThat(run.response().getStatus()).isEqualTo(403);
        assertThat(run.auth()).isNull();
    }

    @Test
    void blankConfiguredServiceSecret_neverMatches() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/internal/v1/listings/l1");
        request.addHeader("X-Internal-Secret", "");

        Run run = run(new HeaderAuthenticationFilter(GATEWAY_SECRET, ""), request);

        assertThat(run.passed()).isFalse();
        assertThat(run.response().getStatus()).isEqualTo(401);
    }

    @Test
    void repeatedServiceSecret_isNotAServiceCall() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/internal/v1/listings/l1");
        request.addHeader("X-Internal-Secret", SERVICE_SECRET);
        request.addHeader("X-Internal-Secret", "other");

        Run run = run(new HeaderAuthenticationFilter(GATEWAY_SECRET, SERVICE_SECRET), request);

        assertThat(run.passed()).isFalse();
        assertThat(run.response().getStatus()).isEqualTo(401);
    }

    @Test
    void serviceCall_withTheSecret_passesWithoutIdentity() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/internal/v1/listings/l1");
        request.addHeader("X-Internal-Secret", SERVICE_SECRET);

        Run run = run(new HeaderAuthenticationFilter(GATEWAY_SECRET, SERVICE_SECRET), request);

        assertThat(run.passed()).isTrue();
        assertThat(run.auth()).isNull();
    }
}
