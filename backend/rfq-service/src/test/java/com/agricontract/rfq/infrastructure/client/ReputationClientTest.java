package com.agricontract.rfq.infrastructure.client;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.agricontract.rfq.application.dto.SellerReputation;
import com.agricontract.rfq.application.exception.DependencyUnavailableException;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

/** Items of getPublicReputationSummaries are matched by organizationId only (answer to Q3 on #947). */
class ReputationClientTest {

    private HttpServer server;
    private String answer;

    private ReputationClient client() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/internal/v1/reputation/public-summaries", exchange -> {
            byte[] body = answer.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
        return new ReputationClient(new InternalHttp(RestClient.builder(), "reputation-service",
                "http://127.0.0.1:" + server.getAddress().getPort(), "secret", 1000, 1000));
    }

    @AfterEach
    void stop() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void itemsAreMatchedByOrganizationId() throws IOException {
        UUID organization = UUID.randomUUID();
        answer = "{\"items\":[{\"organizationId\":\"" + organization + "\",\"score\":81,\"locked\":false}]}";

        Map<UUID, SellerReputation> found = client().lookup(Set.of(organization));

        assertThat(found).containsEntry(organization, new SellerReputation(81, false));
    }

    @Test
    void anItemKeyedByUserIdOnlyFailsTheLookup() throws IOException {
        UUID organization = UUID.randomUUID();
        answer = "{\"items\":[{\"userId\":\"" + organization + "\",\"score\":81,\"locked\":false}]}";
        ReputationClient client = client();

        assertThatThrownBy(() -> client.lookup(Set.of(organization)))
                .isInstanceOf(DependencyUnavailableException.class);
    }
}
