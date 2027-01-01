package com.agricontract.product.infrastructure.file;

import com.agricontract.eventing.correlation.CorrelationIds;
import com.agricontract.product.application.port.PlotFileStore;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

// #1180: both file-service calls send the correlationId of the request, and no header outside one.
class HttpPlotFileStoreTest {

    private static final String FILE_ID = "6f1c1d52-0e1b-4d7a-9c1e-1b2c3d4e5f60";
    private static final String CORRELATION_ID = "3f0b7c1e-5a52-4f0e-9a53-0c1d2e3f4a5b";

    private final List<String> sent = new ArrayList<>();
    private HttpServer server;
    private HttpPlotFileStore store;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            sent.add(exchange.getRequestMethod() + " " + exchange.getRequestHeaders().getFirst(CorrelationIds.HEADER));
            exchange.getRequestBody().readAllBytes();
            byte[] out = ("{\"fileId\":\"" + FILE_ID + "\",\"status\":\"PROCESSING\"}").getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders("POST".equals(exchange.getRequestMethod()) ? 202 : 200, out.length);
            exchange.getResponseBody().write(out);
            exchange.close();
        });
        server.start();
        store = new HttpPlotFileStore("http://127.0.0.1:" + server.getAddress().getPort(), "svc-secret",
                Duration.ofSeconds(2), Duration.ofSeconds(5), new ObjectMapper());
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void sendsTheCorrelationIdOfTheRequest() throws IOException {
        try (CorrelationIds.Scope ignored = CorrelationIds.open(CORRELATION_ID)) {
            callBoth();
        }
        assertThat(sent).containsExactly("POST " + CORRELATION_ID, "GET " + CORRELATION_ID);
    }

    @Test
    void sendsNoCorrelationIdOutsideARequest() throws IOException {
        callBoth();
        assertThat(sent).containsExactly("POST null", "GET null");
    }

    private void callBoth() throws IOException {
        assertThat(store.store("seller-1", "key-1", "image/png", 1, new ByteArrayInputStream(new byte[1])))
                .isEqualTo(new PlotFileStore.StoredFile(FILE_ID, "PROCESSING"));
        try (InputStream body = store.open(FILE_ID).body()) {
            body.readAllBytes();
        }
    }
}
