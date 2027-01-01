package com.agricontract.inspection.infrastructure.client;

import com.agricontract.eventing.correlation.CorrelationIds;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class InternalOrganizationMembershipClientTest {
    @Test void validatesMembershipAndFailsClosedOnDependencyErrors() throws Exception {
        String user=UUID.randomUUID().toString(), org=UUID.randomUUID().toString();
        AtomicInteger status=new AtomicInteger(200);
        AtomicReference<String> response=new AtomicReference<>("""
                {"userId":"%s","organizationId":"%s","tradingRole":"BUYER","organizationStatus":"VERIFIED","permissions":["TRADE"],"suspended":false}
                """.formatted(user,org));
        AtomicReference<String> secret=new AtomicReference<>();
        AtomicReference<String> correlation=new AtomicReference<>();
        HttpServer server=HttpServer.create(new InetSocketAddress("127.0.0.1",0),0);
        server.createContext("/internal/v1/organizations/members/"+user, exchange -> {
            secret.set(exchange.getRequestHeaders().getFirst("X-Internal-Secret"));
            correlation.set(exchange.getRequestHeaders().getFirst(CorrelationIds.HEADER));
            byte[] body=response.get().getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status.get(),body.length); exchange.getResponseBody().write(body); exchange.close();
        });
        server.start();
        try {
            var client=new InternalOrganizationMembershipClient("http://127.0.0.1:"+server.getAddress().getPort(),"secret",2000,2000);
            assertThat(client.find(user).orElseThrow().organizationId()).isEqualTo(org);
            assertThat(secret.get()).isEqualTo("secret");
            assertThat(correlation.get()).isNull();
            String id = UUID.randomUUID().toString();
            try (var scope = CorrelationIds.open(id)) {
                assertThat(client.find(user)).isPresent();
                assertThat(correlation.get()).isEqualTo(id);
                assertThat(CorrelationIds.current()).contains(id);
            }
            assertThat(client.find(user)).isPresent();
            assertThat(correlation.get()).isNull();
            status.set(404); assertThat(client.find(user)).isEmpty();
            status.set(503); assertThatThrownBy(() -> client.find(user)).hasMessage("DEPENDENCY_UNAVAILABLE");
            status.set(200); response.set(response.get().replace(user,UUID.randomUUID().toString()));
            assertThatThrownBy(() -> client.find(user)).hasMessage("DEPENDENCY_UNAVAILABLE");
        } finally { server.stop(0); }
    }
}
