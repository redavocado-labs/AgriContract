package com.agricontract.rfq.infrastructure.client;

import static org.assertj.core.api.Assertions.assertThat;

import com.agricontract.eventing.correlation.CorrelationAutoConfiguration;
import com.agricontract.eventing.correlation.CorrelationIds;
import com.agricontract.rfq.application.dto.CandidateQuery;
import com.agricontract.rfq.application.dto.ConsentCheck;
import com.agricontract.rfq.application.exception.DependencyUnavailableException;
import com.agricontract.rfq.infrastructure.config.RfqConfiguration;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.web.client.RestClientAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/** #1180: the four clients as RfqConfiguration wires them send the correlationId of the message being handled. */
class CorrelationIdForwardingTest {

    private static final String CORRELATION_ID = "3f0b7c1e-5a52-4f0e-9a53-0c1d2e3f4a5b";
    private static final String NONE = "none";
    private static final String[] PATHS = {"/user/internal/v1/organizations/members", "/user/internal/v1/consents/checks",
            "/product/internal/v1/listings/match-candidates", "/reputation/internal/v1/reputation/public-summaries"};

    private final Map<String, String> sent = new ConcurrentHashMap<>();
    private HttpServer server;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        for (String path : PATHS) {
            server.createContext(path, exchange -> {
                String id = exchange.getRequestHeaders().getFirst(CorrelationIds.HEADER);
                sent.put(path, id == null ? NONE : id);
                byte[] body = "{}".getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
                exchange.close();
            });
        }
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void everyClientSendsTheIdOfTheMessage_andNoneOutsideOne() {
        String url = "http://127.0.0.1:" + server.getAddress().getPort();
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(RestClientAutoConfiguration.class,
                        CorrelationAutoConfiguration.class))
                .withUserConfiguration(RfqConfiguration.class)
                .withPropertyValues("user-service.url=" + url + "/user", "product-service.url=" + url + "/product",
                        "reputation-service.url=" + url + "/reputation", "service.internal-secret=secret")
                .run(context -> {
                    List<Runnable> calls = List.of(
                            () -> context.getBean(MembershipClient.class).find(UUID.randomUUID()),
                            () -> context.getBean(ConsentClient.class)
                                    .granted(List.of(ConsentCheck.buyer(UUID.randomUUID()))),
                            () -> context.getBean(MatchCandidateClient.class)
                                    .find(new CandidateQuery("ROBUSTA", BigDecimal.TEN, false, List.of(), 0, 20)),
                            () -> context.getBean(ReputationClient.class).lookup(Set.of(UUID.randomUUID())));

                    try (CorrelationIds.Scope ignored = CorrelationIds.open(CORRELATION_ID)) {
                        calls.forEach(CorrelationIdForwardingTest::ignoringTheAnswer);
                    }
                    assertThat(sent).containsOnlyKeys(PATHS).allSatisfy(
                            (path, id) -> assertThat(id).isEqualTo(CORRELATION_ID));

                    sent.clear();
                    calls.forEach(CorrelationIdForwardingTest::ignoringTheAnswer);
                    assertThat(sent).containsOnlyKeys(PATHS).allSatisfy(
                            (path, id) -> assertThat(id).isEqualTo(NONE));
                });
    }

    /** "{}" is no valid answer for these clients; only the request matters here. */
    private static void ignoringTheAnswer(Runnable call) {
        try {
            call.run();
        } catch (DependencyUnavailableException expected) {
            // the request was sent
        }
    }
}
