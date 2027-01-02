package com.agricontract.gateway;

import com.agricontract.gateway.contract.FrozenErrorEnvelope;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import okhttp3.WebSocket;
import okhttp3.WebSocketListener;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.QueueDispatcher;
import okhttp3.mockwebserver.RecordedRequest;
import okhttp3.mockwebserver.SocketPolicy;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.ReactiveStringRedisTemplate;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.cloud.gateway.route.Route;
import org.springframework.cloud.gateway.route.RouteLocator;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.core.io.buffer.DefaultDataBufferFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtValidationException;
import org.springframework.security.oauth2.jwt.ReactiveJwtDecoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.web.reactive.function.BodyInserters;
import org.springframework.web.reactive.socket.client.ReactorNettyWebSocketClient;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;

/**
 * Boundary test for the gateway edge (verification matrix 13, 14, 16, 17b, 17c and gateway design 3.4/5):
 * a real gateway in front of a fake downstream, asserting what the downstream actually receives.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class GatewayBoundaryTest {

    private static final String SECRET = "it-gateway-secret";
    private static final String VALID_TOKEN = "valid-token";
    private static final String SELLER_TOKEN = "seller-token";
    private static final String ADMIN_TOKEN = "admin-token";
    private static final String OPERATOR_TOKEN = "operator-token";
    private static final String ARBITRATOR_TOKEN = "arbitrator-token";
    private static final String INSPECTOR_TOKEN = "inspector-token";
    private static final String OPERATOR_ARBITRATOR_TOKEN = "operator-arbitrator-token";
    private static final String EXPIRED_TOKEN = "expired-token";
    private static final String LISTING_ID = "3f2b8c1e-7a4d-4e9b-9c2f-1d5e6a7b8c9d";

    private static final MockWebServer downstream = startDownstream();

    @DynamicPropertySource
    static void routeToDownstream(DynamicPropertyRegistry registry) {
        String url = "http://localhost:" + downstream.getPort();
        registry.add("USER_SERVICE_URL", () -> url);
        registry.add("PRODUCT_SERVICE_URL", () -> url);
        registry.add("CONTRACT_SERVICE_URL", () -> url);
        registry.add("ESCROW_SERVICE_URL", () -> url);
        registry.add("BANK_SERVICE_URL", () -> url);
        registry.add("INSPECTION_SERVICE_URL", () -> url);
        registry.add("REPUTATION_SERVICE_URL", () -> url);
        registry.add("PRICING_SERVICE_URL", () -> url);
        registry.add("AUDIT_SERVICE_URL", () -> url);
        registry.add("ANALYTICS_SERVICE_URL", () -> url);
        registry.add("FILE_SERVICE_URL", () -> url);
        registry.add("RFQ_SERVICE_URL", () -> url);
        registry.add("CONVERSATION_SERVICE_URL", () -> url);
        registry.add("CONVERSATION_SERVICE_WS_URL", () -> "ws://localhost:" + downstream.getPort());
        registry.add("NOTIFICATION_SERVICE_URL", () -> url);
        registry.add("NOTIFICATION_SERVICE_WS_URL", () -> "ws://localhost:" + downstream.getPort());
        registry.add("FILE_SERVICE_URL", () -> url);
        registry.add("gateway.internal-secret", () -> SECRET);
        registry.add("gateway.cors.allowed-origins", () -> ALLOWED_ORIGIN);
        // One trusted proxy lets each rate-limit test pick its own client IP through X-Forwarded-For.
        registry.add("gateway.rate-limit.trusted-proxies", () -> "1");
        registry.add("spring.cloud.gateway.httpclient.response-timeout", () -> "1s");
    }

    private static final String ALLOWED_ORIGIN = "http://app.agri.test";
    private static final AtomicInteger CLIENT_IPS = new AtomicInteger(1);

    /** A fresh client IP per test, so per-IP buckets never leak between tests sharing the context. */
    private static String newClientIp() {
        return "10.0.0." + CLIENT_IPS.getAndIncrement();
    }

    @Autowired
    private WebTestClient client;

    @LocalServerPort
    private int port;

    @MockBean
    private ReactiveJwtDecoder jwtDecoder;

    /** The locked-staff denylist (D162); nobody is locked unless a test says so. */
    @MockBean
    private ReactiveStringRedisTemplate redis;

    @Autowired
    private MutableClock clock;

    @Autowired
    private RouteLocator routes;

    /** Lets a test move time past the 30 seconds of a websocket ticket (D160). */
    @TestConfiguration
    static class ClockOverride {
        @Bean
        @Primary
        MutableClock mutableClock() {
            return new MutableClock(Instant.parse("2026-12-22T08:00:00Z"));
        }
    }

    static final class MutableClock extends Clock {
        private volatile Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    }

    @BeforeEach
    void setUp() throws InterruptedException {
        while (downstream.takeRequest(10, TimeUnit.MILLISECONDS) != null) {
            // drain requests left over from a previous test
        }
        // Fresh response queue per test: a response a previous test enqueued but never used must not answer
        // this test's request. Fail-fast still records an unexpected forward and answers it at once.
        QueueDispatcher dispatcher = new QueueDispatcher();
        dispatcher.setFailFast(true);
        downstream.setDispatcher(dispatcher);
        given(redis.hasKey(anyString())).willReturn(Mono.just(false));
        given(jwtDecoder.decode(anyString())).willReturn(Mono.error(new BadJwtException("invalid token")));
        given(jwtDecoder.decode(EXPIRED_TOKEN)).willReturn(Mono.error(new JwtValidationException(
                "Jwt expired", List.of(new OAuth2Error("invalid_token", "Jwt expired", null)))));
        givenToken(VALID_TOKEN, "BUYER");
        givenToken(SELLER_TOKEN, "SELLER");
        givenToken(ADMIN_TOKEN, "ADMIN");
        givenToken(OPERATOR_TOKEN, "OPERATOR");
        givenToken(ARBITRATOR_TOKEN, "ARBITRATOR");
        givenToken(INSPECTOR_TOKEN, "INSPECTOR");
        givenToken(OPERATOR_ARBITRATOR_TOKEN, "OPERATOR", "ARBITRATOR");
    }

    private void givenToken(String token, String... roles) {
        List<String> realmRoles = new ArrayList<>(List.of("default-roles-agricontract", "offline_access"));
        realmRoles.addAll(List.of(roles));
        given(jwtDecoder.decode(token)).willReturn(Mono.just(Jwt.withTokenValue(token)
                .header("alg", "RS256")
                .subject("user-123")
                .claim("email", "user@agri.test")
                .claim("realm_access", Map.of("roles", realmRoles))
                .build()));
    }

    @AfterAll
    static void tearDown() throws IOException {
        downstream.shutdown();
    }

    // Matrix 13: forged identity is ignored

    @Test
    void protectedRoute_forgedIdentityHeaders_downstreamReceivesJwtIdentity() throws InterruptedException {
        downstream.enqueue(new MockResponse().setResponseCode(200));

        client.get().uri("/api/v1/users/me")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + VALID_TOKEN)
                .header("X-User-Id", "attacker")
                .header("X-User-Role", "ADMIN")
                .header("X-User-Email", "attacker@evil.test")
                .header("X-Internal-Secret", "guessed")
                .header("X-Gateway-Secret", "forged")
                .exchange()
                .expectStatus().isOk();

        RecordedRequest received = downstream.takeRequest(2, TimeUnit.SECONDS);
        assertThat(received).isNotNull();
        assertThat(received.getHeaders().values("X-User-Id")).containsExactly("user-123");
        assertThat(received.getHeaders().values("X-User-Role")).containsExactly("BUYER");
        assertThat(received.getHeader("X-User-Email")).isNull();
        assertThat(received.getHeaders().values("X-Gateway-Secret")).containsExactly(SECRET);
        assertThat(received.getHeader("X-Internal-Secret")).isNull();
        assertThat(received.getHeader(HttpHeaders.AUTHORIZATION)).isNull();
    }

    @Test
    void publicRoute_withoutToken_forwardsWithoutIdentityButWithGatewaySecret() throws InterruptedException {
        downstream.enqueue(new MockResponse().setResponseCode(200));

        client.get().uri("/api/v1/listings")
                .header("X-User-Id", "attacker")
                .header("X-User-Role", "ADMIN")
                .exchange()
                .expectStatus().isOk();

        RecordedRequest received = downstream.takeRequest(2, TimeUnit.SECONDS);
        assertThat(received).isNotNull();
        assertThat(received.getHeader("X-User-Id")).isNull();
        assertThat(received.getHeader("X-User-Role")).isNull();
        assertThat(received.getHeaders().values("X-Gateway-Secret")).containsExactly(SECRET);
    }

    @Test
    void publicRoute_withInvalidToken_isRejected() throws InterruptedException {
        client.get().uri("/api/v1/listings")
                .header(HttpHeaders.AUTHORIZATION, "Bearer bad-token")
                .exchange()
                .expectStatus().isUnauthorized();

        assertNotForwarded();
    }

    @Test
    void protectedRoute_withoutToken_isRejected() throws InterruptedException {
        client.get().uri("/api/v1/users/me")
                .exchange()
                .expectStatus().isUnauthorized();

        assertNotForwarded();
    }

    @Test
    void publicPath_withNonGetMethod_requiresToken() throws InterruptedException {
        client.post().uri("/api/v1/listings")
                .exchange()
                .expectStatus().isUnauthorized();

        assertNotForwarded();
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/v1/listings/" + LISTING_ID, "/api/v1/products/" + LISTING_ID})
    void publicDetailRoute_withUuid_isForwardedAnonymously(String path) throws InterruptedException {
        downstream.enqueue(new MockResponse().setResponseCode(200));

        client.get().uri(path)
                .exchange()
                .expectStatus().isOk();

        RecordedRequest received = downstream.takeRequest(2, TimeUnit.SECONDS);
        assertThat(received).isNotNull();
        assertThat(received.getPath()).isEqualTo(path);
        assertThat(received.getHeader("X-User-Id")).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/v1/listings/seller", "/api/v1/products/mine", "/api/v1/listings/not-a-uuid"})
    void reservedSiblingOfPublicDetailRoute_withoutToken_isRejected(String path) throws InterruptedException {
        client.get().uri(path)
                .exchange()
                .expectStatus().isUnauthorized();

        assertNotForwarded();
    }

    @Test
    void reservedSiblingOfPublicDetailRoute_withToken_isForwardedWithIdentity() throws InterruptedException {
        downstream.enqueue(new MockResponse().setResponseCode(200));

        client.get().uri("/api/v1/listings/seller")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + SELLER_TOKEN)
                .exchange()
                .expectStatus().isOk();

        RecordedRequest received = downstream.takeRequest(2, TimeUnit.SECONDS);
        assertThat(received).isNotNull();
        assertThat(received.getHeaders().values("X-User-Role")).containsExactly("SELLER");
    }

    // Matrix 14: internal routes are not public

    @ParameterizedTest
    @ValueSource(strings = {"", VALID_TOKEN, ADMIN_TOKEN, "bad-token", EXPIRED_TOKEN})
    void internalRoute_isNotFoundAndNeverForwarded_regardlessOfBearer(String token) throws InterruptedException {
        for (String path : List.of("/internal", "/internal/v1/users/user-123", "/internal/v1/bank/ledger",
                "/internal/v1/audit/records", "/internal/v1/files/file-1", "/internal/v1/notifications/otp-email")) {
            WebTestClient.RequestHeadersSpec<?> request = client.get().uri(path);
            if (!token.isEmpty()) {
                request = request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
            }

            request.exchange().expectStatus().isNotFound();
        }

        assertNotForwarded();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "bad-token"})
    void internalRoute_nonGetMethod_isNotFoundAndNeverForwarded(String token) throws InterruptedException {
        WebTestClient.RequestHeadersSpec<?> request = client.post().uri("/internal/v1/users/user-123/verify");
        if (!token.isEmpty()) {
            request = request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        }

        request.exchange().expectStatus().isNotFound();

        assertNotForwarded();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/api/v1/users/../../../internal/v1/users/user-123",
            "/api/v1/users/..%2F..%2F..%2Finternal/v1/users/user-123",
            "/api/v1/users/%2e%2e/%2e%2e/%2e%2e/internal/v1/users/user-123"
    })
    void pathTraversalTowardsInternalRoute_isNeverForwarded(String path) throws InterruptedException {
        downstream.enqueue(new MockResponse().setResponseCode(200));

        client.get().uri(URI.create("http://localhost:" + port + path))
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + VALID_TOKEN)
                .exchange()
                .expectStatus().is4xxClientError();

        assertNotForwarded();
    }

    // Route map

    // D147 (#906): /api/v1/notifications/** is routed again, but the OTP API of notification-service stays internal.
    @Test
    void internalNotificationRoute_isNotFound() throws InterruptedException {
        client.post().uri("/internal/v1/notifications/otp-email")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + VALID_TOKEN)
                .exchange()
                .expectStatus().isNotFound();

        assertNotForwarded();
    }

    @Test
    void categoryRoute_isForwardedToProductService() throws InterruptedException {
        downstream.enqueue(new MockResponse().setResponseCode(200));

        client.get().uri("/api/v1/categories")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + VALID_TOKEN)
                .exchange()
                .expectStatus().isOk();

        RecordedRequest received = downstream.takeRequest(2, TimeUnit.SECONDS);
        assertThat(received).isNotNull();
        assertThat(received.getPath()).isEqualTo("/api/v1/categories");
    }

    @Test
    void plotRoute_isForwardedToProductService() throws InterruptedException {
        downstream.enqueue(new MockResponse().setResponseCode(201));

        client.post().uri("/api/v1/plots")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + VALID_TOKEN)
                .exchange()
                .expectStatus().isCreated();

        RecordedRequest received = downstream.takeRequest(2, TimeUnit.SECONDS);
        assertThat(received).isNotNull();
        assertThat(received.getPath()).isEqualTo("/api/v1/plots");
    }

    // Identity: every canonical application role survives, alone or combined

    @ParameterizedTest
    @ValueSource(strings = {"BUYER", "SELLER", "ADMIN", "OPERATOR", "ARBITRATOR", "INSPECTOR"})
    void authenticatedRoute_eachApplicationRole_isForwardedWithThatRole(String role) throws InterruptedException {
        downstream.enqueue(new MockResponse().setResponseCode(200));

        client.get().uri("/api/v1/users/me")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenFor(role))
                .exchange()
                .expectStatus().isOk();

        RecordedRequest received = downstream.takeRequest(2, TimeUnit.SECONDS);
        assertThat(received).isNotNull();
        assertThat(received.getHeaders().values("X-User-Role")).containsExactly(role);
    }

    // user-service rejects OPERATOR+ARBITRATOR; the gateway must forward both so that guard can see the pair.
    @ParameterizedTest
    @CsvSource({
            "GET, /api/v1/users/me",
            "POST, /api/v1/admin/users/user-456/verify"
    })
    void multiRoleToken_forwardsFullRoleSet(String method, String path) throws InterruptedException {
        downstream.enqueue(new MockResponse().setResponseCode(200));

        client.method(HttpMethod.valueOf(method)).uri(path)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + OPERATOR_ARBITRATOR_TOKEN)
                .exchange()
                .expectStatus().isOk();

        RecordedRequest received = downstream.takeRequest(2, TimeUnit.SECONDS);
        assertThat(received).isNotNull();
        assertThat(received.getHeaders().values("X-User-Role")).containsExactly("OPERATOR,ARBITRATOR");
    }

    // Staff gate (gateway design 3.3, SRS v1.6): each routed staff action takes exactly its own role

    private static final List<String> ALL_ROLES = List.of("BUYER", "SELLER", "ADMIN", "OPERATOR", "ARBITRATOR", "INSPECTOR");
    private static final String CONTRACT = "/api/v1/contracts/" + LISTING_ID;

    private static final List<StaffAction> STAFF_ACTIONS = List.of(
            new StaffAction("GET", "/api/v1/admin/users?verificationStatus=PENDING", "OPERATOR"),
            new StaffAction("GET", "/api/v1/admin/users/user-456", "OPERATOR"),
            new StaffAction("POST", "/api/v1/admin/users/user-456/verify", "OPERATOR"),
            new StaffAction("POST", "/api/v1/admin/users/user-456/reject", "OPERATOR"),
            // #978 (#748): KYC document list and download for the OPERATOR review
            new StaffAction("GET", "/api/v1/admin/users/user-456/kyc-documents", "OPERATOR"),
            new StaffAction("GET", "/api/v1/admin/users/user-456/kyc-documents/" + LISTING_ID, "OPERATOR"),
            // D141 (#875): staff accounts
            new StaffAction("POST", "/api/v1/admin/staff", "ADMIN"),
            new StaffAction("POST", "/api/v1/admin/staff/" + LISTING_ID + "/lock", "ADMIN"),
            new StaffAction("POST", "/api/v1/admin/staff/" + LISTING_ID + "/unlock", "ADMIN"),
            new StaffAction("PUT", "/api/v1/admin/staff/" + LISTING_ID + "/inspector-licence", "OPERATOR"),
            new StaffAction("POST", CONTRACT + "/breach-cases/" + LISTING_ID + "/review", "ARBITRATOR"),
            new StaffAction("POST", CONTRACT + "/breach-cases/" + LISTING_ID + "/resolve", "ARBITRATOR"),
            new StaffAction("GET", "/api/v1/arbitration/breach-cases", "ARBITRATOR"),
            new StaffAction("GET", "/api/v1/arbitration/breach-cases?status=OPEN&awaitingApproval=true", "ARBITRATOR"),
            new StaffAction("POST", CONTRACT + "/milestones/" + LISTING_ID + "/force-majeure/resolve", "ARBITRATOR"),
            new StaffAction("GET", "/api/v1/arbitration/force-majeure", "ARBITRATOR"),
            new StaffAction("GET", "/api/v1/arbitration/force-majeure?page=0&size=20", "ARBITRATOR"),
            new StaffAction("POST", CONTRACT + "/milestones/" + LISTING_ID + "/force-majeure", "SELLER"),
            new StaffAction("POST", CONTRACT + "/activation/retry-deposit-lock", "OPERATOR"),
            new StaffAction("POST", CONTRACT + "/activation/cancel/initiate", "BUYER", "SELLER"),
            new StaffAction("POST", CONTRACT + "/activation/cancel/verify", "BUYER", "SELLER"),
            new StaffAction("DELETE", CONTRACT + "/activation/cancel", "BUYER", "SELLER"),
            new StaffAction("POST", CONTRACT + "/withdraw", "BUYER", "SELLER"),
            new StaffAction("POST", CONTRACT + "/breach-cases", "BUYER", "SELLER"),
            new StaffAction("POST", CONTRACT + "/milestones/" + LISTING_ID + "/funding/retry", "OPERATOR"),
            new StaffAction("GET", "/api/v1/contracts/milestone-funding-failures", "OPERATOR"),
            new StaffAction("GET", "/api/v1/contracts/milestone-funding-failures?page=1&size=20", "OPERATOR"),
            new StaffAction("POST", CONTRACT + "/remedy/retry-legs", "OPERATOR"),
            new StaffAction("GET", "/api/v1/admin/categories", "OPERATOR"),
            new StaffAction("POST", "/api/v1/admin/categories/" + LISTING_ID + "/approve", "OPERATOR"),
            new StaffAction("POST", "/api/v1/admin/products/" + LISTING_ID + "/moderate", "OPERATOR"),
            new StaffAction("GET", "/api/v1/admin/plot-reviews", "OPERATOR"),
            new StaffAction("GET", "/api/v1/admin/plot-reviews/" + LISTING_ID, "OPERATOR"),
            new StaffAction("POST", "/api/v1/admin/plot-reviews/" + LISTING_ID + "/decision", "OPERATOR"),
            new StaffAction("GET", "/api/v1/admin/listings", "OPERATOR"),
            new StaffAction("POST", "/api/v1/admin/listings/" + LISTING_ID + "/suspend", "OPERATOR"),
            new StaffAction("POST", "/api/v1/admin/listings/" + LISTING_ID + "/unsuspend", "OPERATOR"),
            new StaffAction("POST", "/api/v1/admin/reputation/actions/propose", "OPERATOR"),
            new StaffAction("POST", "/api/v1/admin/reputation/actions/" + LISTING_ID + "/approve", "ARBITRATOR"),
            new StaffAction("POST", "/api/v1/admin/reputation/actions/" + LISTING_ID + "/reject", "ARBITRATOR"),
            new StaffAction("GET", "/api/v1/admin/reputation/actions", "OPERATOR", "ARBITRATOR"),
            new StaffAction("POST", "/api/v1/inspections/" + LISTING_ID + "/milestones/" + LISTING_ID + "/reports",
                    "INSPECTOR"),
            new StaffAction("POST", "/api/v1/inspections/" + LISTING_ID + "/milestones/" + LISTING_ID + "/report-files",
                    "INSPECTOR"),
            new StaffAction("GET", "/api/v1/inspector/assignments", "INSPECTOR"),
            new StaffAction("POST", "/api/v1/admin/inspections/cases", "OPERATOR"),
            // #993 (D115): the Level 2 organisation allowlist is written by ADMIN only
            new StaffAction("POST", "/api/v1/inspections/level2-organisations", "ADMIN"),
            new StaffAction("PATCH", "/api/v1/inspections/level2-organisations/" + LISTING_ID, "ADMIN"),
            new StaffAction("DELETE", "/api/v1/inspections/level2-organisations/" + LISTING_ID, "ADMIN"),
            new StaffAction("POST", "/api/v1/prices/manual", "OPERATOR"),
            new StaffAction("GET", "/api/v1/admin/prices/sources", "OPERATOR"),
            // #943 (#905): file-service failure rows, OPERATOR only
            new StaffAction("GET", "/api/v1/admin/files/email-intake-failures", "OPERATOR"),
            new StaffAction("GET", "/api/v1/admin/files/email-intake-failures?page=0&size=20", "OPERATOR"),
            new StaffAction("GET", "/api/v1/analytics/terminations?year=2026", "ADMIN"),
            new StaffAction("GET", "/api/v1/analytics/escrow-effectiveness?month=2026-10", "ADMIN"),
            new StaffAction("GET", "/api/v1/admin/analytics/overview", "ADMIN"),
            new StaffAction("GET", "/api/v1/admin/role-changes", "ADMIN"),
            new StaffAction("GET", "/api/v1/admin/kyc-reads", "ADMIN"),
            new StaffAction("GET", "/api/v1/admin/security/system-locks", "ADMIN"),
            new StaffAction("GET", "/api/v1/admin/audit/contracts/" + LISTING_ID + "/export", "ADMIN"),
            // D97 (#630): a contract's evidence log, parties only, no staff fallback
            new StaffAction("GET", "/api/v1/audit/contracts/" + LISTING_ID + "/records", "BUYER", "SELLER"),
            new StaffAction("GET", "/api/v1/audit/contracts/" + LISTING_ID + "/verification", "BUYER", "SELLER"),
            // #838: dispute read of a contract conversation, organization reviews, EUDR package queue
            new StaffAction("GET", "/api/v1/admin/conversations?contractId=" + LISTING_ID, "OPERATOR", "ARBITRATOR"),
            new StaffAction("GET", "/api/v1/admin/conversations/" + LISTING_ID + "/messages", "OPERATOR", "ARBITRATOR"),
            new StaffAction("GET", "/api/v1/admin/organizations", "OPERATOR"),
            new StaffAction("GET", "/api/v1/admin/organizations/reviews", "OPERATOR"),
            // downloadOrganizationReviewDocument: its own route with the download timeout (gateway design 5.1)
            new StaffAction("GET", "/api/v1/admin/organizations/reviews/" + LISTING_ID + "/documents/" + LISTING_ID,
                    "OPERATOR"),
            new StaffAction("POST", "/api/v1/admin/organizations/reviews/" + LISTING_ID + "/approval", "OPERATOR"),
            new StaffAction("POST", "/api/v1/admin/organizations/" + LISTING_ID + "/members/" + LISTING_ID
                    + "/emergency-suspension", "OPERATOR"),
            new StaffAction("GET", "/api/v1/admin/eudr/evidence-packages", "OPERATOR"),
            new StaffAction("POST", "/api/v1/admin/eudr/evidence-packages/" + LISTING_ID + "/regeneration", "OPERATOR"),
            // searchAccounts: read-only, the one deliberate multi-role staff path (gateway design 3.3, 22/12/2026)
            new StaffAction("GET", "/api/v1/admin/accounts?q=Coop", "ADMIN", "OPERATOR", "ARBITRATOR"),
            new StaffAction("GET", "/api/v1/admin/accounts?role=OPERATOR&page=0&size=20", "ADMIN", "OPERATOR",
                    "ARBITRATOR"),
            // #906: staff contract reads, arbitration read, failed money legs, Level 1.5 assignments and price
            // ingestion failures
            new StaffAction("GET", "/api/v1/admin/contracts?q=abc", "OPERATOR"),
            new StaffAction("GET", "/api/v1/admin/contracts/" + LISTING_ID, "OPERATOR"),
            new StaffAction("GET", "/api/v1/arbitration/contracts/" + LISTING_ID, "ARBITRATOR"),
            new StaffAction("GET", "/api/v1/escrows/failed-legs", "OPERATOR"),
            new StaffAction("GET", "/api/v1/admin/inspections/assignments?status=PENDING", "OPERATOR"),
            new StaffAction("GET", "/api/v1/admin/prices/ingestion-failures", "OPERATOR"),
            // #1125: account recovery decisions, the caller's bank account, dead letters of one service
            new StaffAction("GET", "/api/v1/admin/account-recovery/requests?status=SUBMITTED", "OPERATOR"),
            new StaffAction("POST", "/api/v1/admin/account-recovery/requests/" + LISTING_ID + "/decision", "OPERATOR"),
            new StaffAction("GET", "/api/v1/admin/account-recovery/requests/" + LISTING_ID, "OPERATOR"),
            new StaffAction("GET", "/api/v1/admin/account-recovery/requests/" + LISTING_ID
                    + "/documents/ID_DOCUMENT", "OPERATOR"),
            new StaffAction("GET", "/api/v1/bank/accounts/me", "BUYER", "SELLER"),
            new StaffAction("GET", "/api/v1/admin/dlq/user/messages?status=OPEN", "OPERATOR", "ADMIN"),
            new StaffAction("POST", "/api/v1/admin/dlq/user/messages/" + LISTING_ID + "/decision", "ADMIN"),
            new StaffAction("POST", "/api/v1/admin/dlq/user/messages/" + LISTING_ID + "/replay", "OPERATOR"),
            new StaffAction("POST", "/api/v1/admin/dlq/user/messages/" + LISTING_ID + "/park", "OPERATOR")
    );

    private record StaffAction(String method, String path, String... allowedRoles) {
    }

    static Stream<Arguments> allowedStaffRequests() {
        return STAFF_ACTIONS.stream().flatMap(action -> Stream.of(action.allowedRoles())
                .map(role -> Arguments.of(role, action.method(), action.path())));
    }

    static Stream<Arguments> wrongRoleStaffRequests() {
        return STAFF_ACTIONS.stream().flatMap(action -> ALL_ROLES.stream()
                .filter(role -> !List.of(action.allowedRoles()).contains(role))
                .map(role -> Arguments.of(role, action.method(), action.path())));
    }

    @ParameterizedTest(name = "{0} {1} {2}")
    @MethodSource("allowedStaffRequests")
    void staffAction_withItsRole_isForwardedWithJwtIdentity(String role, String method, String path)
            throws InterruptedException {
        downstream.enqueue(new MockResponse().setResponseCode(200));

        client.method(HttpMethod.valueOf(method)).uri(path)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenFor(role))
                .exchange()
                .expectStatus().isOk();

        RecordedRequest received = downstream.takeRequest(2, TimeUnit.SECONDS);
        assertThat(received).isNotNull();
        assertThat(received.getMethod()).isEqualTo(method);
        assertThat(received.getPath()).isEqualTo(path);
        assertThat(received.getHeaders().values("X-User-Id")).containsExactly("user-123");
        assertThat(received.getHeaders().values("X-User-Role")).containsExactly(role);
    }

    @ParameterizedTest(name = "{0} {1} {2}")
    @MethodSource("wrongRoleStaffRequests")
    void staffAction_withAnyOtherRole_isForbiddenAndNeverForwarded(String role, String method, String path)
            throws InterruptedException {
        client.method(HttpMethod.valueOf(method)).uri(path)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenFor(role))
                .header("X-User-Role", "ADMIN,OPERATOR,ARBITRATOR")
                .exchange()
                .expectStatus().isForbidden()
                .expectBody().jsonPath("$.code").isEqualTo("FORBIDDEN");

        assertNotForwarded();
    }

    // Exact staff matchers must not swallow the Buyer/Seller contract wildcard next to them.
    @Test
    void participantContractAction_nextToStaffActions_staysAuthenticatedOnly() throws InterruptedException {
        downstream.enqueue(new MockResponse().setResponseCode(200));

        client.post().uri(CONTRACT + "/breach-cases/" + LISTING_ID + "/contest")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + VALID_TOKEN)
                .exchange()
                .expectStatus().isOk();

        assertThat(downstream.takeRequest(2, TimeUnit.SECONDS)).isNotNull();
    }

    @Test
    void adminUserRoute_withoutToken_isRejected() throws InterruptedException {
        client.post().uri("/api/v1/admin/users/user-456/verify")
                .exchange()
                .expectStatus().isUnauthorized();

        assertNotForwarded();
    }

    // Public Phase 2 routes: reference prices and audit hash need no JWT

    @Test
    void publicPriceRoutes_withoutToken_areForwardedAnonymously() throws InterruptedException {
        for (String path : List.of("/api/v1/prices/COFFEE/DAK_LAK", "/api/v1/prices/COFFEE/DAK_LAK/items",
                // #943 (#902)
                "/api/v1/prices/COFFEE/DAK_LAK/history?from=2026-11-01&to=2026-11-30",
                "/api/v1/prices/overview")) {
            downstream.enqueue(new MockResponse().setResponseCode(200));

            client.get().uri(path)
                    .header("X-User-Id", "attacker")
                    .exchange()
                    .expectStatus().isOk();

            RecordedRequest received = downstream.takeRequest(2, TimeUnit.SECONDS);
            assertThat(received).isNotNull();
            assertThat(received.getPath()).isEqualTo(path);
            assertThat(received.getHeader("X-User-Id")).isNull();
        }
    }

    // #943: only the listed file-service path is exposed; anonymous callers and other file-service paths never reach it
    @ParameterizedTest
    @CsvSource({
            "GET, /api/v1/admin/files/email-intake-failures",
            "POST, /api/v1/prices/overview",
            "GET, /api/v1/prices/COFFEE/DAK_LAK/other"
    })
    void fileAndPriceSiblings_withoutToken_are401AndNeverForwarded(String method, String path)
            throws InterruptedException {
        client.method(HttpMethod.valueOf(method)).uri(path)
                .exchange()
                .expectStatus().isUnauthorized();

        assertNotForwarded();
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/v1/files/" + LISTING_ID, "/internal/v1/files/" + LISTING_ID})
    void fileServicePathsOutsideAdminFiles_areNotRoutedToFileService(String path) throws InterruptedException {
        client.get().uri(path)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + OPERATOR_TOKEN)
                .exchange()
                .expectStatus().isNotFound();

        assertNotForwarded();
    }

    @Test
    void publicReferenceRoutes_withoutToken_areForwardedAnonymously() throws InterruptedException {
        for (String path : List.of("/api/v1/listings/suggestions?q=ca", "/api/v1/reference/provinces",
                "/api/v1/reference/business-days?from=2026-09-01&to=2026-09-30", "/api/v1/public/stats")) {
            downstream.enqueue(new MockResponse().setResponseCode(200));

            client.get().uri(path)
                    .header("X-User-Id", "attacker")
                    .exchange()
                    .expectStatus().isOk();

            RecordedRequest received = downstream.takeRequest(2, TimeUnit.SECONDS);
            assertThat(received).isNotNull();
            assertThat(received.getPath()).isEqualTo(path);
            assertThat(received.getHeader("X-User-Id")).isNull();
        }
    }

    @Test
    void manualPrice_withoutToken_isRejected() throws InterruptedException {
        client.post().uri("/api/v1/prices/manual")
                .exchange()
                .expectStatus().isUnauthorized();

        assertNotForwarded();
    }

    @Test
    void auditHash_withoutJwt_isForwardedWithApiKeyUntouched() throws InterruptedException {
        downstream.enqueue(new MockResponse().setResponseCode(200));

        client.get().uri("/api/v1/security/audit-hash?contractId=" + LISTING_ID)
                .header("X-Forwarded-For", newClientIp())
                .header("X-Api-Key", "verifier-key")
                .header("X-User-Role", "ADMIN")
                .exchange()
                .expectStatus().isOk();

        RecordedRequest received = downstream.takeRequest(2, TimeUnit.SECONDS);
        assertThat(received).isNotNull();
        assertThat(received.getHeaders().values("X-Api-Key")).containsExactly("verifier-key");
        assertThat(received.getHeader("X-User-Role")).isNull();
        assertThat(received.getHeaders().values("X-Gateway-Secret")).containsExactly(SECRET);
    }

    // #1024: the public "verify document signature" page needs no token, and a stale one in the browser is ignored
    @ParameterizedTest
    @ValueSource(strings = {"", VALID_TOKEN, EXPIRED_TOKEN})
    void documentSigningCertificate_isForwardedAnonymously(String token) throws InterruptedException {
        downstream.enqueue(new MockResponse().setResponseCode(200));

        WebTestClient.RequestHeadersSpec<?> request = client.get()
                .uri("/api/v1/public/document-signing-certificate")
                .header("X-User-Id", "attacker");
        if (!token.isEmpty()) {
            request = request.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        }
        request.exchange().expectStatus().isOk();

        RecordedRequest received = downstream.takeRequest(2, TimeUnit.SECONDS);
        assertThat(received).isNotNull();
        assertThat(received.getPath()).isEqualTo("/api/v1/public/document-signing-certificate");
        assertThat(received.getHeader("X-User-Id")).isNull();
        assertThat(received.getHeader(HttpHeaders.AUTHORIZATION)).isNull();
        assertThat(received.getHeaders().values("X-Gateway-Secret")).containsExactly(SECRET);
    }

    @ParameterizedTest
    @ValueSource(strings = {"POST", "PUT", "DELETE"})
    void documentSigningCertificate_otherMethods_are404AndNeverForwarded(String method) throws InterruptedException {
        client.method(HttpMethod.valueOf(method)).uri("/api/v1/public/document-signing-certificate")
                .exchange()
                .expectStatus().isNotFound();

        assertNotForwarded();
    }

    // #1024: the rule opens one exact path; siblings under /api/v1/public stay behind the authenticated default
    @ParameterizedTest
    @ValueSource(strings = {"/api/v1/public/other", "/api/v1/public/document-signing-certificate/extra",
            "/api/v1/public"})
    void otherPublicPaths_withoutToken_are401AndNeverForwarded(String path) throws InterruptedException {
        client.get().uri(path)
                .exchange()
                .expectStatus().isUnauthorized();

        assertNotForwarded();
    }

    // #630: the party evidence log carries the usual identity, and audit-service decides whether the caller is a party
    @Test
    void partyAuditTrail_isForwardedWithTheGatewaySecretAndJwtIdentity() throws InterruptedException {
        downstream.enqueue(new MockResponse().setResponseCode(200));

        client.get().uri("/api/v1/audit/contracts/" + LISTING_ID + "/records")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenFor("SELLER"))
                .header("X-Gateway-Secret", "forged")
                .header("X-User-Id", "someone-else")
                .exchange()
                .expectStatus().isOk();

        RecordedRequest received = downstream.takeRequest(2, TimeUnit.SECONDS);
        assertThat(received).isNotNull();
        assertThat(received.getPath()).isEqualTo("/api/v1/audit/contracts/" + LISTING_ID + "/records");
        assertThat(received.getHeaders().values("X-Gateway-Secret")).containsExactly(SECRET);
        assertThat(received.getHeaders().values("X-User-Id")).containsExactly("user-123");
        assertThat(received.getHeaders().values("X-User-Role")).containsExactly("SELLER");
    }

    @Test
    void partyAuditTrail_withoutToken_is401AndNeverForwarded() throws InterruptedException {
        client.get().uri("/api/v1/audit/contracts/" + LISTING_ID + "/verification")
                .exchange()
                .expectStatus().isUnauthorized();

        assertNotForwarded();
    }

    @Test
    void reputationPublicSummary_requiresToken() throws InterruptedException {
        client.get().uri("/api/v1/reputation/user-456/public-summary")
                .exchange()
                .expectStatus().isUnauthorized();
        assertNotForwarded();

        downstream.enqueue(new MockResponse().setResponseCode(200));
        client.get().uri("/api/v1/reputation/user-456/public-summary")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + VALID_TOKEN)
                .exchange()
                .expectStatus().isOk();
        assertThat(downstream.takeRequest(2, TimeUnit.SECONDS)).isNotNull();
    }

    @Test
    void escrowStatement_isParticipantAuthenticated() throws InterruptedException {
        String path = "/api/v1/escrows/statements?from=2026-10-01T00:00:00Z&to=2026-10-31T23:59:59Z";
        client.get().uri(path)
                .exchange()
                .expectStatus().isUnauthorized();
        assertNotForwarded();

        downstream.enqueue(new MockResponse().setResponseCode(200).setHeader("Content-Type", "text/csv"));
        client.get().uri(path)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + SELLER_TOKEN)
                .exchange()
                .expectStatus().isOk();
        RecordedRequest received = downstream.takeRequest(2, TimeUnit.SECONDS);
        assertThat(received).isNotNull();
        assertThat(received.getHeaders().values("X-User-Role")).containsExactly("SELLER");
    }

    // External Verifier (gateway design 3.4): signed body, no JWT, 64 KB cap, per-IP bucket

    @ParameterizedTest
    @ValueSource(strings = {"/api/v1/security/emergency-lock", "/api/v1/security/emergency-unlock"})
    void verifierRoute_forwardsRawBodyWithoutUserIdentity_evenWithStrayBearer(String path) throws InterruptedException {
        String signed = "{\"keyId\":\"verifier-1\",\"signedPayload\":\"eyJhY3Rpb24iOiJMT0NLIn0\",\"signature\":\"MEUCIQ\"}";
        downstream.enqueue(new MockResponse().setResponseCode(204));

        client.post().uri(path)
                .header("X-Forwarded-For", newClientIp())
                .header(HttpHeaders.AUTHORIZATION, "Bearer bad-token")
                .header("X-User-Id", "attacker")
                .header("X-User-Role", "ADMIN")
                .header(HttpHeaders.CONTENT_TYPE, "application/json")
                .bodyValue(signed)
                .exchange()
                .expectStatus().isNoContent();

        RecordedRequest received = downstream.takeRequest(2, TimeUnit.SECONDS);
        assertThat(received).isNotNull();
        assertThat(received.getPath()).isEqualTo(path);
        assertThat(received.getBody().readUtf8()).isEqualTo(signed);
        assertThat(received.getHeader(HttpHeaders.AUTHORIZATION)).isNull();
        assertThat(received.getHeader("X-User-Id")).isNull();
        assertThat(received.getHeader("X-User-Role")).isNull();
        assertThat(received.getHeaders().values("X-Gateway-Secret")).containsExactly(SECRET);
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "PUT", "DELETE"})
    void verifierRoute_otherMethod_isNotFound(String method) throws InterruptedException {
        client.method(HttpMethod.valueOf(method)).uri("/api/v1/security/emergency-lock")
                .header("X-Forwarded-For", newClientIp())
                .exchange()
                .expectStatus().isNotFound();

        assertNotForwarded();
    }

    @Test
    void verifierRoute_bodyAtCap_isForwarded() throws InterruptedException {
        downstream.enqueue(new MockResponse().setResponseCode(204));

        client.post().uri("/api/v1/security/emergency-lock")
                .header("X-Forwarded-For", newClientIp())
                .bodyValue(new byte[VERIFIER_CAP])
                .exchange()
                .expectStatus().isNoContent();

        RecordedRequest received = downstream.takeRequest(2, TimeUnit.SECONDS);
        assertThat(received).isNotNull();
        assertThat(received.getBodySize()).isEqualTo(VERIFIER_CAP);
    }

    @Test
    void verifierRoute_declaredBodyOverCap_isRejectedWith413() throws InterruptedException {
        client.post().uri("/api/v1/security/emergency-lock")
                .header("X-Forwarded-For", newClientIp())
                .bodyValue(new byte[VERIFIER_CAP + 1])
                .exchange()
                .expectStatus().isEqualTo(413);

        assertNotForwarded();
    }

    @Test
    void verifierRoute_chunkedBodyOverCap_isRejectedWith413() throws InterruptedException {
        client.post().uri("/api/v1/security/emergency-unlock")
                .header("X-Forwarded-For", newClientIp())
                .body(BodyInserters.fromDataBuffers(chunks(VERIFIER_CAP / 2, VERIFIER_CAP / 2 + 1)))
                .exchange()
                .expectStatus().isEqualTo(413);

        assertNotForwarded();
    }

    @Test
    void verifierRoute_chunkedBodyUnderCap_isForwardedByteForByte() throws InterruptedException {
        downstream.enqueue(new MockResponse().setResponseCode(204));

        client.post().uri("/api/v1/security/emergency-unlock")
                .header("X-Forwarded-For", newClientIp())
                .body(BodyInserters.fromDataBuffers(chunks(1000, 2000)))
                .exchange()
                .expectStatus().isNoContent();

        RecordedRequest received = downstream.takeRequest(2, TimeUnit.SECONDS);
        assertThat(received).isNotNull();
        assertThat(received.getHeader(HttpHeaders.CONTENT_LENGTH)).isEqualTo("3000");
        byte[] body = received.getBody().readByteArray();
        assertThat(body).hasSize(3000);
        for (int i = 0; i < body.length; i++) {
            assertThat(body[i]).isEqualTo((byte) i);
        }
    }

    @Test
    void verifierRoute_overPerIpLimit_isRejectedWith429AndNeverForwarded() throws InterruptedException {
        String ip = newClientIp();
        for (int i = 0; i < VERIFIER_LIMIT; i++) {
            downstream.enqueue(new MockResponse().setResponseCode(204));
            client.post().uri("/api/v1/security/emergency-lock")
                    .header("X-Forwarded-For", ip)
                    .bodyValue("{}")
                    .exchange()
                    .expectStatus().isNoContent();
        }
        for (int i = 0; i < VERIFIER_LIMIT; i++) {
            assertThat(downstream.takeRequest(2, TimeUnit.SECONDS)).isNotNull();
        }

        client.post().uri("/api/v1/security/emergency-unlock")
                .header("X-Forwarded-For", ip)
                .bodyValue("{}")
                .exchange()
                .expectStatus().isEqualTo(429)
                .expectHeader().exists("Retry-After")
                // #993: an ErrorEnvelope, not an empty body
                .expectBody().jsonPath("$.code").isEqualTo("TOO_MANY_REQUESTS")
                .jsonPath("$.status").isEqualTo(429);
        assertNotForwarded();

        // The bucket is per client IP: another verifier is unaffected.
        downstream.enqueue(new MockResponse().setResponseCode(204));
        client.post().uri("/api/v1/security/emergency-lock")
                .header("X-Forwarded-For", newClientIp())
                .bodyValue("{}")
                .exchange()
                .expectStatus().isNoContent();
        assertThat(downstream.takeRequest(2, TimeUnit.SECONDS)).isNotNull();
    }

    // Edge policies (gateway design 5.1, 5.2, 5.4)

    @Test
    void jsonRoute_bodyOverDefaultCap_isRejectedWith413() throws InterruptedException {
        byte[] body = client.post().uri("/api/v1/contracts")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + VALID_TOKEN)
                .bodyValue(new byte[1024 * 1024 + 1])
                .exchange()
                .expectStatus().isEqualTo(413)
                .expectBody().returnResult().getResponseBodyContent();

        // #993: the FE reads why from an ErrorEnvelope instead of an empty body
        try {
            JsonNode envelope = new ObjectMapper().readTree(body);
            FrozenErrorEnvelope.assertValid(envelope);
            assertThat(envelope.get("code").asText()).isEqualTo("PAYLOAD_TOO_LARGE");
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }

        assertNotForwarded();
    }

    @Test
    void writeRequest_downstreamDropsConnection_isSentExactlyOnce() throws InterruptedException {
        downstream.enqueue(new MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST));

        client.post().uri("/api/v1/contracts")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + VALID_TOKEN)
                .bodyValue("{\"listingId\":\"" + LISTING_ID + "\"}")
                .exchange()
                .expectStatus().is5xxServerError();

        assertThat(downstream.takeRequest(2, TimeUnit.SECONDS)).isNotNull();
        assertNotForwarded();
    }

    @Test
    void downstreamTimeout_isGatewayTimeoutAndNotFabricated() {
        downstream.enqueue(new MockResponse().setResponseCode(200).setHeadersDelay(3, TimeUnit.SECONDS));

        client.get().uri("/api/v1/users/me")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + VALID_TOKEN)
                .exchange()
                .expectStatus().isEqualTo(504);
    }

    @Test
    void corsPreflight_fromAllowedOrigin_isAnsweredWithoutToken() throws InterruptedException {
        client.options().uri("/api/v1/contracts")
                .header(HttpHeaders.ORIGIN, ALLOWED_ORIGIN)
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST")
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "Authorization, Idempotency-Key")
                .exchange()
                .expectStatus().isOk()
                .expectHeader().valueEquals(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, ALLOWED_ORIGIN)
                .expectHeader().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS);

        assertNotForwarded();
    }

    @Test
    void corsPreflight_fromUnknownOrigin_isForbidden() throws InterruptedException {
        client.options().uri("/api/v1/contracts")
                .header(HttpHeaders.ORIGIN, "http://evil.test")
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST")
                .exchange()
                .expectStatus().isForbidden()
                .expectHeader().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN);

        assertNotForwarded();
    }

    // #531: one X-Correlation-Id per request, forwarded downstream and returned on every response

    private static final String CORRELATION = "X-Correlation-Id";
    private static final String UUID_REGEX =
            "^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$";

    @Test
    void requestWithoutCorrelationId_getsGeneratedOne_downstreamAndOnResponse() throws InterruptedException {
        downstream.enqueue(new MockResponse().setResponseCode(200));

        String returned = client.get().uri("/api/v1/listings")
                .exchange()
                .expectStatus().isOk()
                .expectHeader().valueMatches(CORRELATION, UUID_REGEX)
                .returnResult(Void.class).getResponseHeaders().getFirst(CORRELATION);

        RecordedRequest received = downstream.takeRequest(2, TimeUnit.SECONDS);
        assertThat(received).isNotNull();
        assertThat(received.getHeaders().values(CORRELATION)).containsExactly(returned);
    }

    @Test
    void requestWithValidCorrelationId_keepsIt_evenIfDownstreamEchoesAnother() throws InterruptedException {
        String correlationId = "0b9d6f3e-5c2a-4e8b-9f1d-7a6c5b4e3d2f";
        downstream.enqueue(new MockResponse().setResponseCode(200).setHeader(CORRELATION, "downstream-value"));

        client.get().uri("/api/v1/users/me")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + VALID_TOKEN)
                .header(CORRELATION, correlationId)
                .exchange()
                .expectStatus().isOk()
                .expectHeader().values(CORRELATION, values -> assertThat(values).containsExactly(correlationId));

        RecordedRequest received = downstream.takeRequest(2, TimeUnit.SECONDS);
        assertThat(received).isNotNull();
        assertThat(received.getHeaders().values(CORRELATION)).containsExactly(correlationId);
    }

    @ParameterizedTest
    @ValueSource(strings = {"not-a-uuid", "1-1-1-1-1", "0b9d6f3e-5c2a-4e8b-9f1d-7a6c5b4e3d2f;drop"})
    void requestWithInvalidCorrelationId_isReplaced(String invalid) throws InterruptedException {
        downstream.enqueue(new MockResponse().setResponseCode(200));

        String returned = client.get().uri("/api/v1/listings")
                .header(CORRELATION, invalid)
                .exchange()
                .expectStatus().isOk()
                .expectHeader().valueMatches(CORRELATION, UUID_REGEX)
                .returnResult(Void.class).getResponseHeaders().getFirst(CORRELATION);

        RecordedRequest received = downstream.takeRequest(2, TimeUnit.SECONDS);
        assertThat(received).isNotNull();
        assertThat(received.getHeaders().values(CORRELATION)).containsExactly(returned);
    }

    @Test
    void unauthenticatedRejection_carriesCorrelationId() throws InterruptedException {
        String correlationId = "0b9d6f3e-5c2a-4e8b-9f1d-7a6c5b4e3d2f";

        client.get().uri("/api/v1/users/me")
                .header(CORRELATION, correlationId)
                .exchange()
                .expectStatus().isUnauthorized()
                .expectHeader().valueEquals(CORRELATION, correlationId);

        assertNotForwarded();
    }

    @Test
    void forbiddenAndNotFoundRejections_carryCorrelationId() throws InterruptedException {
        client.get().uri("/api/v1/admin/users")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + VALID_TOKEN)
                .exchange()
                .expectStatus().isForbidden()
                .expectHeader().valueMatches(CORRELATION, UUID_REGEX);

        client.get().uri("/internal/v1/users/user-123")
                .exchange()
                .expectStatus().isNotFound()
                .expectHeader().valueMatches(CORRELATION, UUID_REGEX);

        assertNotForwarded();
    }

    @Test
    void downstreamTimeout_carriesCorrelationId() {
        downstream.enqueue(new MockResponse().setResponseCode(200).setHeadersDelay(3, TimeUnit.SECONDS));

        client.get().uri("/api/v1/users/me")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + VALID_TOKEN)
                .exchange()
                .expectStatus().isEqualTo(504)
                .expectHeader().valueMatches(CORRELATION, UUID_REGEX);
    }

    private static final int VERIFIER_CAP = 64 * 1024;
    private static final int VERIFIER_LIMIT = 10;

    /** Two body chunks with no Content-Length, so the client sends Transfer-Encoding: chunked. */
    private static Flux<DataBuffer> chunks(int first, int second) {
        byte[] bytes = new byte[first + second];
        for (int i = 0; i < bytes.length; i++) {
            bytes[i] = (byte) i;
        }
        DefaultDataBufferFactory factory = DefaultDataBufferFactory.sharedInstance;
        return Flux.just(
                factory.wrap(java.util.Arrays.copyOfRange(bytes, 0, first)),
                factory.wrap(java.util.Arrays.copyOfRange(bytes, first, bytes.length)));
    }

    private static String tokenFor(String role) {
        return switch (role) {
            case "BUYER" -> VALID_TOKEN;
            case "SELLER" -> SELLER_TOKEN;
            case "ADMIN" -> ADMIN_TOKEN;
            case "OPERATOR" -> OPERATOR_TOKEN;
            case "ARBITRATOR" -> ARBITRATOR_TOKEN;
            case "INSPECTOR" -> INSPECTOR_TOKEN;
            default -> throw new IllegalArgumentException(role);
        };
    }

    // ---------- #663: the gateway's own 401/403 are the frozen ErrorEnvelope ----------

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String CLIENT_CORRELATION_ID = "3f2b8c1e-7a4d-4e5f-9b6a-1c2d3e4f5a6b";

    private record ErrorReply(JsonNode body, HttpHeaders headers) {
    }

    private static ErrorReply errorReply(WebTestClient.ResponseSpec response, int status) throws IOException {
        var result = response.expectStatus().isEqualTo(status)
                .expectHeader().contentType("application/json")
                .expectBody().returnResult();
        JsonNode body = JSON.readTree(result.getResponseBodyContent());
        FrozenErrorEnvelope.assertValid(body);
        assertThat(body.path("status").asInt()).isEqualTo(status);
        return new ErrorReply(body, result.getResponseHeaders());
    }

    @Test
    void missingToken_isAnUnauthorizedErrorEnvelope_withTheRequestsCorrelationId() throws Exception {
        WebTestClient.ResponseSpec response = client.get().uri("/api/v1/users/me")
                .header(CORRELATION, CLIENT_CORRELATION_ID)
                .exchange()
                .expectHeader().valueEquals(CORRELATION, CLIENT_CORRELATION_ID)
                .expectHeader().valueEquals(HttpHeaders.WWW_AUTHENTICATE, "Bearer");

        JsonNode body = errorReply(response, 401).body();
        assertThat(body.path("code").asText()).isEqualTo("UNAUTHORIZED");
        assertThat(body.path("path").asText()).isEqualTo("/api/v1/users/me");
        assertThat(body.path("traceId").asText()).isEqualTo(CLIENT_CORRELATION_ID);
        assertNotForwarded();
    }

    @ParameterizedTest
    @ValueSource(strings = {"bad-token", EXPIRED_TOKEN})
    void invalidOrExpiredToken_isAnUnauthorizedErrorEnvelope(String token) throws Exception {
        WebTestClient.ResponseSpec response = client.get().uri("/api/v1/users/me")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .exchange()
                .expectHeader().valueEquals(HttpHeaders.WWW_AUTHENTICATE, "Bearer error=\"invalid_token\"");

        JsonNode body = errorReply(response, 401).body();
        assertThat(body.path("code").asText()).isEqualTo("UNAUTHORIZED");
        assertThat(body.path("message").asText()).doesNotContain(token);
        assertNotForwarded();
    }

    // SEC-040 of the security suite: a BUYER reads the KYC queue
    @Test
    void roleDenied_isAForbiddenErrorEnvelope_withAGeneratedCorrelationIdWhenTheClientSentNone() throws Exception {
        WebTestClient.ResponseSpec response = client.get().uri("/api/v1/admin/users?verificationStatus=PENDING")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenFor("BUYER"))
                .exchange();

        ErrorReply reply = errorReply(response, 403);
        JsonNode body = reply.body();
        assertThat(body.path("code").asText()).isEqualTo("FORBIDDEN");
        assertThat(body.path("path").asText()).isEqualTo("/api/v1/admin/users");
        String correlationId = reply.headers().getFirst(CORRELATION);
        assertThat(correlationId).isNotBlank();
        assertThat(body.path("traceId").asText()).isEqualTo(correlationId);
        assertNotForwarded();
    }

    // #838: routes of rfq, conversation, organizations, consents, EUDR and product images (gateway design 3, 02/12/2026)

    @ParameterizedTest
    @CsvSource({
            "GET, /api/v1/rfqs",
            "POST, /api/v1/rfqs/" + LISTING_ID + "/publish",
            "GET, /api/v1/conversations/unread-count",
            "POST, /api/v1/conversations/" + LISTING_ID + "/messages",
            "GET, /api/v1/organizations/me/members",
            "POST, /api/v1/organizations/invitations/" + LISTING_ID + "/accept",
            "GET, /api/v1/consents",
            "PUT, /api/v1/consents",
            "GET, /api/v1/eudr/evidence-packages",
            "GET, /api/v1/eudr/evidence-packages/" + LISTING_ID + "/files/PDF",
            "POST, /api/v1/product-images"
    })
    void collaborationRoute_withToken_isForwardedWithJwtIdentity(String method, String path)
            throws InterruptedException {
        downstream.enqueue(new MockResponse().setResponseCode(200));

        client.method(HttpMethod.valueOf(method)).uri(path)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + SELLER_TOKEN)
                .header("X-User-Id", "attacker")
                .exchange()
                .expectStatus().isOk();

        RecordedRequest received = downstream.takeRequest(2, TimeUnit.SECONDS);
        assertThat(received).isNotNull();
        assertThat(received.getPath()).isEqualTo(path);
        assertThat(received.getHeaders().values("X-User-Id")).containsExactly("user-123");
        assertThat(received.getHeaders().values("X-User-Role")).containsExactly("SELLER");
        assertThat(received.getHeaders().values("X-Gateway-Secret")).containsExactly(SECRET);
        assertThat(received.getHeader(HttpHeaders.AUTHORIZATION)).isNull();
    }

    @ParameterizedTest
    @CsvSource({
            "GET, /api/v1/rfqs",
            "GET, /api/v1/conversations",
            "GET, /api/v1/organizations/me",
            "GET, /api/v1/consents",
            "GET, /api/v1/consents/history",
            "GET, /api/v1/consents/statements/terms",
            "GET, /api/v1/eudr/evidence-packages",
            "POST, /api/v1/product-images",
            "GET, /api/v1/product-images/not-a-uuid",
            "GET, /api/v1/admin/conversations",
            "GET, /api/v1/admin/organizations/reviews",
            "GET, /api/v1/admin/eudr/evidence-packages",
            "GET, /ws/v1/conversations"
    })
    void collaborationRoute_withoutToken_is401AndNeverForwarded(String method, String path)
            throws InterruptedException {
        client.method(HttpMethod.valueOf(method)).uri(path)
                .exchange()
                .expectStatus().isUnauthorized();

        assertNotForwarded();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/api/v1/product-images/" + LISTING_ID,
            "/api/v1/consents/statements/TERMS_OF_USE"
    })
    void publicCollaborationRead_withoutToken_isForwardedWithoutIdentity(String path) throws InterruptedException {
        downstream.enqueue(new MockResponse().setResponseCode(200));

        client.get().uri(path)
                .header("X-User-Id", "attacker")
                .exchange()
                .expectStatus().isOk();

        RecordedRequest received = downstream.takeRequest(2, TimeUnit.SECONDS);
        assertThat(received).isNotNull();
        assertThat(received.getPath()).isEqualTo(path);
        assertThat(received.getHeader("X-User-Id")).isNull();
        assertThat(received.getHeaders().values("X-Gateway-Secret")).containsExactly(SECRET);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/internal/v1/rfqs/" + LISTING_ID + "/summary",
            "/internal/v1/listings/match-candidates",
            "/internal/v1/organizations/" + LISTING_ID + "/members/user-123",
            "/internal/v1/consents/user-123"
    })
    void newInternalPaths_areNotFoundAndNeverForwarded(String path) throws InterruptedException {
        client.get().uri(path)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + ADMIN_TOKEN)
                .exchange()
                .expectStatus().isNotFound();

        assertNotForwarded();
    }

    @Test
    void representativeRequest_withoutToken_isForwardedWithoutIdentity_evenAboveTheJsonCap()
            throws InterruptedException {
        downstream.enqueue(new MockResponse().setResponseCode(202));
        byte[] letter = new byte[2 * 1024 * 1024];

        client.post().uri("/api/v1/public/organizations/representative-requests")
                .header("X-Forwarded-For", newClientIp())
                .header("X-User-Id", "attacker")
                .bodyValue(letter)
                .exchange()
                .expectStatus().isAccepted();

        RecordedRequest received = downstream.takeRequest(2, TimeUnit.SECONDS);
        assertThat(received).isNotNull();
        assertThat(received.getBodySize()).isEqualTo(letter.length);
        assertThat(received.getHeader("X-User-Id")).isNull();
        assertThat(received.getHeaders().values("X-Gateway-Secret")).containsExactly(SECRET);
    }

    @Test
    void representativeRequest_overPerIpLimit_isRejectedWith429AndNeverForwarded() throws InterruptedException {
        String ip = newClientIp();
        for (int i = 0; i < REPRESENTATIVE_REQUEST_LIMIT; i++) {
            downstream.enqueue(new MockResponse().setResponseCode(202));
            client.post().uri("/api/v1/public/organizations/representative-requests")
                    .header("X-Forwarded-For", ip)
                    .bodyValue("form")
                    .exchange()
                    .expectStatus().isAccepted();
        }
        for (int i = 0; i < REPRESENTATIVE_REQUEST_LIMIT; i++) {
            assertThat(downstream.takeRequest(2, TimeUnit.SECONDS)).isNotNull();
        }

        client.post().uri("/api/v1/public/organizations/representative-requests")
                .header("X-Forwarded-For", ip)
                .bodyValue("form")
                .exchange()
                .expectStatus().isEqualTo(429)
                .expectHeader().exists("Retry-After");
        assertNotForwarded();
    }

    @Test
    void productImageUpload_above5MiB_isRejectedWith413() throws InterruptedException {
        client.post().uri("/api/v1/product-images")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + SELLER_TOKEN)
                .bodyValue(new byte[5 * 1024 * 1024 + 1])
                .exchange()
                .expectStatus().isEqualTo(413);

        assertNotForwarded();
    }

    // D160 (gateway design 2.1): websocket tickets

    @Test
    void wsTicket_withToken_isIssuedByTheGatewayItself() throws Exception {
        JsonNode body = JSON.readTree(client.post().uri("/api/v1/ws-tickets")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + VALID_TOKEN)
                .exchange()
                .expectStatus().isCreated()
                .expectHeader().contentTypeCompatibleWith("application/json")
                .expectBody().returnResult().getResponseBody());

        assertThat(body.size()).isEqualTo(2);
        assertThat(body.path("ticket").asText()).hasSizeBetween(32, 128);
        assertThat(Instant.parse(body.path("expiresAt").asText())).isEqualTo(clock.instant().plusSeconds(30));
        assertNotForwarded();
    }

    @Test
    void wsTicket_withoutToken_is401AndNoTicketIsIssued() throws InterruptedException {
        client.post().uri("/api/v1/ws-tickets")
                .exchange()
                .expectStatus().isUnauthorized()
                .expectBody().jsonPath("$.code").isEqualTo("UNAUTHORIZED");

        assertNotForwarded();
    }

    @Test
    void conversationWebsocket_ticketOpensOneSocketWithTheJwtIdentity_thenIsRefused() throws InterruptedException {
        String ticket = issueTicket(VALID_TOKEN);

        RecordedRequest handshake = openConversationSocket(ticket);
        assertThat(handshake.getPath()).isEqualTo("/ws/v1/conversations");
        assertThat(handshake.getHeaders().values("X-User-Id")).containsExactly("user-123");
        assertThat(handshake.getHeaders().values("X-User-Role")).containsExactly("BUYER");
        assertThat(handshake.getHeaders().values("X-Gateway-Secret")).containsExactly(SECRET);
        assertThat(handshake.getHeader(HttpHeaders.AUTHORIZATION)).isNull();

        client.get().uri("/ws/v1/conversations?ticket=" + ticket)
                .exchange()
                .expectStatus().isUnauthorized()
                .expectBody().jsonPath("$.code").isEqualTo("UNAUTHORIZED");
        assertNotForwarded();
    }

    @Test
    void conversationWebsocket_expiredTicket_is401AndNeverForwarded() throws InterruptedException {
        String ticket = issueTicket(VALID_TOKEN);
        clock.advance(Duration.ofSeconds(30));

        client.get().uri("/ws/v1/conversations?ticket=" + ticket)
                .exchange()
                .expectStatus().isUnauthorized();
        assertNotForwarded();
    }

    @ParameterizedTest
    @ValueSource(strings = {"/ws/v1/conversations", "/ws/v1/conversations?ticket=unknown-ticket-of-forty-characters-xx"})
    void conversationWebsocket_withoutAValidTicket_is401EvenWithABearerToken(String uri) throws InterruptedException {
        client.get().uri(uri)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + VALID_TOKEN)
                .exchange()
                .expectStatus().isUnauthorized();
        assertNotForwarded();
    }

    @Test
    void ticketOnAnHttpRoute_isIgnoredAndStaysUnused() throws InterruptedException {
        String ticket = issueTicket(VALID_TOKEN);

        client.get().uri("/api/v1/users/me?ticket=" + ticket)
                .exchange()
                .expectStatus().isUnauthorized();
        assertNotForwarded();

        // the HTTP route never redeemed it, so it still opens its one socket
        assertThat(openConversationSocket(ticket).getHeaders().values("X-User-Id")).containsExactly("user-123");
    }

    // #993: a token that passed the signature check but names nobody, or holds no application role, gets the
    // ErrorEnvelope on a routed path and on the gateway's own ticket endpoint
    @ParameterizedTest
    @CsvSource({
            "GET, /api/v1/users/me, no-subject, 401, UNAUTHORIZED",
            "GET, /api/v1/users/me, no-role, 403, FORBIDDEN",
            "POST, /api/v1/ws-tickets, no-subject, 401, UNAUTHORIZED",
            "POST, /api/v1/ws-tickets, no-role, 403, FORBIDDEN"
    })
    void tokenWithoutSubjectOrRole_isRefusedWithTheErrorEnvelope(String method, String path, String token, int status,
                                                                  String code) throws Exception {
        givenToken("no-role");
        given(jwtDecoder.decode("no-subject")).willReturn(Mono.just(Jwt.withTokenValue("no-subject")
                .header("alg", "RS256")
                .claim("realm_access", Map.of("roles", List.of("BUYER")))
                .build()));

        byte[] body = client.method(HttpMethod.valueOf(method)).uri(path)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .header("X-Correlation-Id", "8f14e45f-ceea-467f-a8d2-0d6b8f9e1c11")
                .exchange()
                .expectStatus().isEqualTo(status)
                .expectBody().returnResult().getResponseBody();

        JsonNode envelope = JSON.readTree(body);
        FrozenErrorEnvelope.assertValid(envelope);
        assertThat(envelope.get("code").asText()).isEqualTo(code);
        assertThat(envelope.get("traceId").asText()).isEqualTo("8f14e45f-ceea-467f-a8d2-0d6b8f9e1c11");
        assertNotForwarded();
    }

    // D162 (gateway design 2.2): locked staff denylist

    @Test
    void lockedUser_is401OnEveryRoute_andNothingIsForwarded() throws InterruptedException {
        given(redis.hasKey("locked-user:user-123")).willReturn(Mono.just(true));

        client.get().uri("/api/v1/admin/organizations/reviews")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + OPERATOR_TOKEN)
                .exchange()
                .expectStatus().isUnauthorized()
                .expectHeader().valueEquals(HttpHeaders.WWW_AUTHENTICATE, "Bearer error=\"invalid_token\"")
                .expectBody().jsonPath("$.code").isEqualTo("UNAUTHORIZED");
        client.post().uri("/api/v1/ws-tickets")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + OPERATOR_TOKEN)
                .exchange()
                .expectStatus().isUnauthorized();
        // a token is still checked on a public route, so a locked token is not let through there either
        client.get().uri("/api/v1/listings")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + OPERATOR_TOKEN)
                .exchange()
                .expectStatus().isUnauthorized();
        assertNotForwarded();
    }

    @Test
    void userLockedAfterTheTicketWasIssued_cannotOpenTheSocket() throws InterruptedException {
        String ticket = issueTicket(VALID_TOKEN);
        given(redis.hasKey("locked-user:user-123")).willReturn(Mono.just(true));

        client.get().uri("/ws/v1/conversations?ticket=" + ticket)
                .exchange()
                .expectStatus().isUnauthorized();
        assertNotForwarded();
    }

    @Test
    void redisError_letsTheRequestThrough() throws InterruptedException {
        given(redis.hasKey(anyString())).willReturn(Mono.error(new RedisConnectionFailureException("redis down")));
        downstream.enqueue(new MockResponse().setResponseCode(200));

        client.get().uri("/api/v1/users/me")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + VALID_TOKEN)
                .exchange()
                .expectStatus().isOk();

        RecordedRequest received = downstream.takeRequest(2, TimeUnit.SECONDS);
        assertThat(received).isNotNull();
        assertThat(received.getHeaders().values("X-User-Id")).containsExactly("user-123");
    }

    private String issueTicket(String token) {
        byte[] body = client.post().uri("/api/v1/ws-tickets")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                .exchange()
                .expectStatus().isCreated()
                .expectBody().returnResult().getResponseBody();
        try {
            return JSON.readTree(body).path("ticket").asText();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private RecordedRequest openConversationSocket(String ticket) throws InterruptedException {
        return openSocket("/ws/v1/conversations", ticket,
                "{\"conversationId\":\"c1\",\"messageId\":\"m1\",\"sequence\":1}");
    }

    /** Opens the websocket with the ticket, receives one push and returns the handshake the service saw. */
    private RecordedRequest openSocket(String path, String ticket, String push) throws InterruptedException {
        downstream.enqueue(new MockResponse().withWebSocketUpgrade(new WebSocketListener() {
            @Override
            public void onOpen(WebSocket webSocket, okhttp3.Response response) {
                webSocket.send(push);
            }

            // Answers the close the client starts once it has the push. Closing right after send() races the proxy:
            // the close can overtake the push and the client receives nothing.
            @Override
            public void onClosing(WebSocket webSocket, int code, String reason) {
                webSocket.close(1000, "done");
            }
        }));
        HttpHeaders headers = new HttpHeaders();
        headers.set("X-User-Id", "attacker");
        headers.set("X-User-Role", "ADMIN");
        List<String> pushed = new java.util.concurrent.CopyOnWriteArrayList<>();

        new ReactorNettyWebSocketClient()
                .execute(URI.create("ws://localhost:" + port + path + "?ticket=" + ticket), headers,
                        session -> session.receive().take(1)
                                .doOnNext(message -> pushed.add(message.getPayloadAsText()))
                                .then())
                .block(Duration.ofSeconds(5));

        assertThat(pushed).containsExactly(push);
        RecordedRequest handshake = downstream.takeRequest(2, TimeUnit.SECONDS);
        assertThat(handshake).isNotNull();
        return handshake;
    }

    // #906: routes of the planned read APIs of #897-#905 (gateway design 3, x-auth / x-roles of each operation)

    @ParameterizedTest
    @CsvSource({
            "BUYER, GET, /api/v1/notifications/mine?page=0&size=20",
            "SELLER, POST, /api/v1/notifications/mine/read",
            "OPERATOR, GET, /api/v1/notifications/preferences",
            "BUYER, PUT, /api/v1/notifications/preferences",
            "BUYER, GET, /api/v1/listings/saved",
            "BUYER, PUT, /api/v1/listings/" + LISTING_ID + "/saved",
            "BUYER, DELETE, /api/v1/listings/" + LISTING_ID + "/saved",
            "SELLER, POST, /api/v1/listings/" + LISTING_ID + "/reopen",
            "SELLER, POST, /api/v1/listings/" + LISTING_ID + "/close",
            "SELLER, GET, /api/v1/categories/mine",
            "SELLER, GET, /api/v1/products/mine",
            "SELLER, POST, /api/v1/products/" + LISTING_ID + "/archive",
            "BUYER, GET, /api/v1/escrows/summary",
            "SELLER, GET, /api/v1/escrows/entries",
            "OPERATOR, GET, /api/v1/escrows/contracts/" + LISTING_ID,
            "BUYER, GET, /api/v1/contracts/my-tasks",
            "SELLER, GET, /api/v1/contracts/my-milestones",
            "BUYER, GET, /api/v1/contracts/my-disputes",
            "SELLER, GET, /api/v1/contracts/my-files",
            "BUYER, POST, /api/v1/contracts/quote"
    })
    void plannedAuthenticatedRoute_withToken_isForwardedWithJwtIdentity(String role, String method, String path)
            throws InterruptedException {
        downstream.enqueue(new MockResponse().setResponseCode(200));

        client.method(HttpMethod.valueOf(method)).uri(path)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenFor(role))
                .header("X-User-Id", "attacker")
                .exchange()
                .expectStatus().isOk();

        RecordedRequest received = downstream.takeRequest(2, TimeUnit.SECONDS);
        assertThat(received).isNotNull();
        assertThat(received.getMethod()).isEqualTo(method);
        assertThat(received.getPath()).isEqualTo(path);
        assertThat(received.getHeaders().values("X-User-Id")).containsExactly("user-123");
        assertThat(received.getHeaders().values("X-User-Role")).containsExactly(role);
        assertThat(received.getHeaders().values("X-Gateway-Secret")).containsExactly(SECRET);
        assertThat(received.getHeader(HttpHeaders.AUTHORIZATION)).isNull();
    }

    @ParameterizedTest
    @CsvSource({
            "GET, /api/v1/notifications/mine",
            "GET, /api/v1/listings/saved",
            "POST, /api/v1/listings/" + LISTING_ID + "/reopen",
            "GET, /api/v1/categories/mine",
            "GET, /api/v1/products/mine",
            "GET, /api/v1/escrows/summary",
            "GET, /api/v1/contracts/my-tasks",
            "POST, /api/v1/contracts/quote",
            "GET, /api/v1/admin/listings",
            "GET, /api/v1/admin/contracts",
            "GET, /api/v1/admin/files/email-intake-failures",
            "GET, /ws/v1/notifications",
            "GET, /api/v1/admin/account-recovery/requests",
            "POST, /api/v1/admin/account-recovery/requests/" + LISTING_ID + "/decision",
            "GET, /api/v1/bank/accounts/me",
            "GET, /api/v1/admin/dlq/bank/messages",
            "POST, /api/v1/admin/dlq/bank/messages/" + LISTING_ID + "/decision",
            "POST, /api/v1/admin/dlq/bank/messages/" + LISTING_ID + "/replay",
            "POST, /api/v1/admin/dlq/bank/messages/" + LISTING_ID + "/park",
            "GET, /api/v1/public/account-recovery/requests",
            // only the exact public reads are open, not their siblings or other methods
            "GET, /api/v1/reference/other",
            "POST, /api/v1/public/stats",
            "GET, /api/v1/public/other"
    })
    void plannedProtectedRoute_withoutToken_is401AndNeverForwarded(String method, String path)
            throws InterruptedException {
        client.method(HttpMethod.valueOf(method)).uri(path)
                .exchange()
                .expectStatus().isUnauthorized();

        assertNotForwarded();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/api/v1/listings/suggestions?q=ca",
            "/api/v1/reference/provinces",
            "/api/v1/reference/business-days?from=2026-12-01&to=2026-12-31",
            "/api/v1/public/stats"
    })
    void plannedPublicRead_withoutToken_isForwardedWithoutIdentity(String path) throws InterruptedException {
        downstream.enqueue(new MockResponse().setResponseCode(200));

        client.get().uri(path)
                .header("X-User-Id", "attacker")
                .header("X-User-Role", "ADMIN")
                .exchange()
                .expectStatus().isOk();

        RecordedRequest received = downstream.takeRequest(2, TimeUnit.SECONDS);
        assertThat(received).isNotNull();
        assertThat(received.getPath()).isEqualTo(path);
        assertThat(received.getHeader("X-User-Id")).isNull();
        assertThat(received.getHeader("X-User-Role")).isNull();
        assertThat(received.getHeaders().values("X-Gateway-Secret")).containsExactly(SECRET);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/internal/v1/contracts/" + LISTING_ID + "/dispute-status",
            "/internal/v1/notifications/otp-sms"
    })
    void plannedInternalPaths_areNotFoundAndNeverForwarded(String path) throws InterruptedException {
        client.get().uri(path)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + ARBITRATOR_TOKEN)
                .exchange()
                .expectStatus().isNotFound();

        assertNotForwarded();
    }

    @Test
    void notificationWebsocket_ticketOpensTheSocketWithTheJwtIdentity() throws InterruptedException {
        RecordedRequest handshake = openSocket("/ws/v1/notifications", issueTicket(SELLER_TOKEN),
                "{\"kind\":\"UNREAD_COUNT\",\"unreadCount\":3}");

        assertThat(handshake.getPath()).isEqualTo("/ws/v1/notifications");
        assertThat(handshake.getHeaders().values("X-User-Id")).containsExactly("user-123");
        assertThat(handshake.getHeaders().values("X-User-Role")).containsExactly("SELLER");
        assertThat(handshake.getHeaders().values("X-Gateway-Secret")).containsExactly(SECRET);
        assertThat(handshake.getHeader(HttpHeaders.AUTHORIZATION)).isNull();
    }

    @Test
    void notificationWebsocket_bearerTokenWithoutATicket_is401() throws InterruptedException {
        client.get().uri("/ws/v1/notifications")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + SELLER_TOKEN)
                .exchange()
                .expectStatus().isUnauthorized();
        assertNotForwarded();
    }

    // #1125: account recovery, dead letters

    /** The names of the DlqService parameter in supplementary-services-api.yaml. */
    @ParameterizedTest
    @ValueSource(strings = {"contract", "escrow", "bank", "audit", "user", "product", "rfq", "notification",
            "conversation", "analytics", "file", "reputation", "inspection"})
    void deadLetters_goToTheServiceNamedInThePath(String service) {
        for (String path : List.of("/messages", "/messages/" + LISTING_ID + "/replay")) {
            MockServerWebExchange exchange = MockServerWebExchange.from(
                    MockServerHttpRequest.get("/api/v1/admin/dlq/" + service + path));

            Route route = routes.getRoutes()
                    .filterWhen(candidate -> Mono.from(candidate.getPredicate().apply(exchange)))
                    .blockFirst(Duration.ofSeconds(5));

            assertThat(route).isNotNull();
            assertThat(route.getId()).isEqualTo(service + "-service");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"pricing", "unknown", "USER", "user-service"})
    void deadLetters_ofAnUnknownService_are404AndNeverForwarded(String service) throws InterruptedException {
        client.get().uri("/api/v1/admin/dlq/" + service + "/messages")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + OPERATOR_TOKEN)
                .exchange()
                .expectStatus().isNotFound();

        assertNotForwarded();
    }

    @ParameterizedTest
    @ValueSource(strings = {"/phone", "/phone/confirm", "/email/confirm", "/contacts", "/contacts/confirm", "/requests",
            "/requests/" + LISTING_ID + "/objection"})
    void accountRecovery_withoutToken_isForwardedWithoutIdentity(String step) throws InterruptedException {
        downstream.enqueue(new MockResponse().setResponseCode(202));

        client.post().uri("/api/v1/public/account-recovery" + step)
                .header("X-Forwarded-For", newClientIp())
                .header("X-User-Id", "attacker")
                .header("X-User-Role", "ADMIN")
                .bodyValue("{}")
                .exchange()
                .expectStatus().isAccepted();

        RecordedRequest received = downstream.takeRequest(2, TimeUnit.SECONDS);
        assertThat(received).isNotNull();
        assertThat(received.getPath()).isEqualTo("/api/v1/public/account-recovery" + step);
        assertThat(received.getHeader("X-User-Id")).isNull();
        assertThat(received.getHeader("X-User-Role")).isNull();
        assertThat(received.getHeaders().values("X-Gateway-Secret")).containsExactly(SECRET);
    }

    @Test
    void accountRecoveryForm_takesTwoFullDocuments_theOtherStepsKeepTheJsonCap() throws InterruptedException {
        downstream.enqueue(new MockResponse().setResponseCode(202));
        byte[] form = new byte[20 * 1024 * 1024 + 4096];

        client.post().uri("/api/v1/public/account-recovery/requests")
                .header("X-Forwarded-For", newClientIp())
                .bodyValue(form)
                .exchange()
                .expectStatus().isAccepted();
        RecordedRequest received = downstream.takeRequest(2, TimeUnit.SECONDS);
        assertThat(received).isNotNull();
        assertThat(received.getBodySize()).isEqualTo(form.length);

        client.post().uri("/api/v1/public/account-recovery/phone")
                .header("X-Forwarded-For", newClientIp())
                .bodyValue(new byte[1024 * 1024 + 1])
                .exchange()
                .expectStatus().isEqualTo(413);
        assertNotForwarded();
    }

    @ParameterizedTest
    @CsvSource({"/requests, /requests, 5", "/phone, /phone/confirm, 10"})
    void accountRecovery_overPerIpLimit_isRejectedWith429AndNeverForwarded(String step, String nextStep, int limit)
            throws InterruptedException {
        String ip = newClientIp();
        for (int i = 0; i < limit; i++) {
            downstream.enqueue(new MockResponse().setResponseCode(202));
            client.post().uri("/api/v1/public/account-recovery" + step)
                    .header("X-Forwarded-For", ip)
                    .bodyValue("{}")
                    .exchange()
                    .expectStatus().isAccepted();
            assertThat(downstream.takeRequest(2, TimeUnit.SECONDS)).isNotNull();
        }

        client.post().uri("/api/v1/public/account-recovery" + nextStep)
                .header("X-Forwarded-For", ip)
                .bodyValue("{}")
                .exchange()
                .expectStatus().isEqualTo(429)
                .expectHeader().exists("Retry-After");
        assertNotForwarded();
    }

    private static final int REPRESENTATIVE_REQUEST_LIMIT = 5;

    private static void assertNotForwarded() throws InterruptedException {
        assertThat(downstream.takeRequest(300, TimeUnit.MILLISECONDS))
                .as("request must not reach the downstream service")
                .isNull();
    }

    private static MockWebServer startDownstream() {
        MockWebServer server = new MockWebServer();
        try {
            server.start();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return server;
    }
}
