package com.agricontract.user.infrastructure.consent;

import com.agricontract.eventing.correlation.CorrelationIds;
import com.agricontract.user.application.exception.DependencyUnavailableException;
import com.agricontract.user.domain.exception.ConsentNotFoundException;
import com.agricontract.user.domain.model.vo.ConsentScopeType;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// getRfqSummaryInternal and getListingOwnerInternal (#851) against a local HTTP server.
class HttpConsentScopeOwnersTest {

    private static final String ID = "9b0c8f0e-2f43-4a51-9d8c-1d6f3f1e7a10";
    private static final String OWNER = "6f1c2a5e-0000-4000-8000-000000000001";

    private static final String CORRELATION_ID = "3f0b7c1e-5a52-4f0e-9a53-0c1d2e3f4a5b";

    private final List<String> calls = new ArrayList<>();
    private final List<String> correlationIds = new ArrayList<>();
    private HttpServer server;
    private HttpConsentScopeOwners owners;
    private int status = 200;
    private String body = "{}";

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            calls.add(exchange.getRequestURI().getPath() + " "
                    + exchange.getRequestHeaders().getFirst("X-Internal-Secret"));
            correlationIds.add(exchange.getRequestHeaders().getFirst(CorrelationIds.HEADER));
            byte[] out = body.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, out.length);
            exchange.getResponseBody().write(out);
            exchange.close();
        });
        server.start();
        String url = "http://127.0.0.1:" + server.getAddress().getPort();
        owners = new HttpConsentScopeOwners(url + "/product", url + "/rfq/", "svc-secret", Duration.ofSeconds(2),
                Duration.ofSeconds(5), new ObjectMapper());
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void asksTheOwningService() {
        body = "{\"rfqId\":\"" + ID + "\",\"buyerOrganizationId\":\"" + OWNER + "\"}";
        assertThat(owners.ownerOrganizationId(ConsentScopeType.RFQ, ID)).isEqualTo(OWNER);
        body = "{\"listingId\":\"" + ID + "\",\"sellerOrganizationId\":\"" + OWNER + "\"}";
        assertThat(owners.ownerOrganizationId(ConsentScopeType.LISTING, ID)).isEqualTo(OWNER);
        assertThat(calls).containsExactly("/rfq/internal/v1/rfqs/" + ID + "/summary svc-secret",
                "/product/internal/v1/listings/" + ID + "/owner svc-secret");
    }

    @Test
    void anUnknownScopeIs404_andEverythingElseIsUnavailable() {
        status = 404;
        assertThatThrownBy(() -> owners.ownerOrganizationId(ConsentScopeType.RFQ, ID))
                .isInstanceOf(ConsentNotFoundException.class);
        for (int failure : new int[] {401, 500, 503}) {
            status = failure;
            unavailable(ConsentScopeType.LISTING);
        }
        status = 200;
        for (String bad : new String[] {"{}", "{\"sellerOrganizationId\":null}", "not json"}) {
            body = bad;
            unavailable(ConsentScopeType.LISTING);
        }
        server.stop(0);
        unavailable(ConsentScopeType.RFQ);
    }

    @Test
    void aContract_hasNoOwnerReadYet() {
        unavailable(ConsentScopeType.CONTRACT);
        assertThat(calls).isEmpty();
    }

    @Test
    void sendsTheCorrelationIdOfTheRequest_andNoneOutsideOne() {
        body = "{\"buyerOrganizationId\":\"" + OWNER + "\"}";
        try (CorrelationIds.Scope ignored = CorrelationIds.open(CORRELATION_ID)) {
            owners.ownerOrganizationId(ConsentScopeType.RFQ, ID);
        }
        owners.ownerOrganizationId(ConsentScopeType.RFQ, ID);

        assertThat(correlationIds).containsExactly(CORRELATION_ID, null);
    }

    private void unavailable(ConsentScopeType type) {
        assertThatThrownBy(() -> owners.ownerOrganizationId(type, ID))
                .isInstanceOf(DependencyUnavailableException.class);
    }
}
