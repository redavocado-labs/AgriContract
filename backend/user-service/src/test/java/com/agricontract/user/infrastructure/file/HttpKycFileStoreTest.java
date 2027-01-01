package com.agricontract.user.infrastructure.file;

import com.agricontract.eventing.correlation.CorrelationIds;
import com.agricontract.user.application.exception.FileServiceUnavailableException;
import com.agricontract.user.application.exception.KycFileInvalidException;
import com.agricontract.user.application.exception.KycFileTooLargeException;
import com.agricontract.user.application.port.KycFileStore;
import com.agricontract.user.domain.exception.KycDocumentConflictException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.Headers;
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
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// The file-service calls of #748 against a local HTTP server: headers sent and each status mapped.
class HttpKycFileStoreTest {

    private static final String FILE_ID = "6f1c1d52-0e1b-4d7a-9c1e-1b2c3d4e5f60";
    private static final String CORRELATION_ID = "3f0b7c1e-5a52-4f0e-9a53-0c1d2e3f4a5b";
    private static final byte[] PDF = "%PDF-1.4 test".getBytes(StandardCharsets.UTF_8);

    private HttpServer server;
    private HttpKycFileStore store;
    private final AtomicReference<Integer> status = new AtomicReference<>(202);
    private final AtomicReference<String> body = new AtomicReference<>("");
    private final List<String> calls = new ArrayList<>();
    private final List<String> correlationIds = new ArrayList<>();
    private final AtomicReference<Headers> lastHeaders = new AtomicReference<>();
    private final AtomicReference<byte[]> lastBody = new AtomicReference<>();

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            calls.add(exchange.getRequestMethod() + " " + exchange.getRequestURI().getPath());
            correlationIds.add(exchange.getRequestHeaders().getFirst(CorrelationIds.HEADER));
            lastHeaders.set(exchange.getRequestHeaders());
            lastBody.set(exchange.getRequestBody().readAllBytes());
            byte[] out = body.get().getBytes(StandardCharsets.UTF_8);
            if (status.get() == 200) {
                exchange.getResponseHeaders().set("Content-Type", "application/pdf");
            }
            exchange.sendResponseHeaders(status.get(), out.length == 0 ? -1 : out.length);
            if (out.length > 0) {
                exchange.getResponseBody().write(out);
            }
            exchange.close();
        });
        server.start();
        store = new HttpKycFileStore("http://127.0.0.1:" + server.getAddress().getPort(), "svc-secret",
                Duration.ofSeconds(2), Duration.ofSeconds(5), new ObjectMapper());
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void store_streamsTheBodyOnBehalfOfTheOwner() {
        body.set("{\"fileId\":\"" + FILE_ID.toUpperCase() + "\",\"status\":\"PROCESSING\"}");

        KycFileStore.StoredFile stored = store.store("seller-1", "key-1", "application/pdf", PDF.length,
                new ByteArrayInputStream(PDF));

        assertThat(stored).isEqualTo(new KycFileStore.StoredFile(FILE_ID, "PROCESSING"));
        assertThat(calls).containsExactly("POST /internal/v1/files");
        assertThat(lastHeaders.get().getFirst("X-Internal-Secret")).isEqualTo("svc-secret");
        assertThat(lastHeaders.get().getFirst("X-Acting-User-Id")).isEqualTo("seller-1");
        assertThat(lastHeaders.get().getFirst("Idempotency-Key")).isEqualTo("key-1");
        assertThat(lastHeaders.get().getFirst("Content-Type")).isEqualTo("application/pdf");
        assertThat(lastBody.get()).isEqualTo(PDF);
    }

    @Test
    void store_mapsRefusalsAndOutages() {
        status.set(413);
        assertThatThrownBy(() -> store.store("u", "k", "image/png", 1, new ByteArrayInputStream(new byte[1])))
                .isInstanceOf(KycFileTooLargeException.class);
        status.set(400);
        assertThatThrownBy(() -> store.store("u", "k", "image/png", 1, new ByteArrayInputStream(new byte[1])))
                .isInstanceOf(KycFileInvalidException.class);
        status.set(503);
        assertThatThrownBy(() -> store.store("u", "k", "image/png", 1, new ByteArrayInputStream(new byte[1])))
                .isInstanceOf(FileServiceUnavailableException.class);
        status.set(202);
        body.set("{\"fileId\":\"nope\",\"status\":\"READY\"}");
        assertThatThrownBy(() -> store.store("u", "k", "image/png", 1, new ByteArrayInputStream(new byte[1])))
                .isInstanceOf(FileServiceUnavailableException.class);
    }

    @Test
    void confirmAttached_sameKeyOnEveryRetry_failedFileIsNoError() {
        status.set(204);
        store.confirmAttached(FILE_ID);
        String firstKey = lastHeaders.get().getFirst("Idempotency-Key");
        store.confirmAttached(FILE_ID);

        assertThat(calls).containsOnly("POST /internal/v1/files/" + FILE_ID + "/confirm-attached");
        assertThat(lastHeaders.get().getFirst("Idempotency-Key")).isEqualTo(firstKey);
        status.set(409);
        store.confirmAttached(FILE_ID);
        status.set(500);
        assertThatThrownBy(() -> store.confirmAttached(FILE_ID)).isInstanceOf(FileServiceUnavailableException.class);
    }

    @Test
    void open_streamsTheBytes_anythingElseIsUnavailable() throws IOException {
        status.set(200);
        body.set("%PDF-1.4 test");

        KycFileStore.FileContent content = store.open(FILE_ID);

        assertThat(calls).containsExactly("GET /internal/v1/files/" + FILE_ID);
        assertThat(content.contentType()).isEqualTo("application/pdf");
        assertThat(content.contentLength()).isEqualTo(PDF.length);
        try (InputStream in = content.body()) {
            assertThat(in.readAllBytes()).isEqualTo(PDF);
        }
        status.set(404);
        body.set("");
        assertThatThrownBy(() -> store.open(FILE_ID)).isInstanceOf(FileServiceUnavailableException.class);
    }

    @Test
    void delete_goneIsDone_legalHoldIsAConflict() {
        status.set(204);
        store.delete(FILE_ID);
        assertThat(calls).containsExactly("DELETE /internal/v1/files/" + FILE_ID);
        assertThat(lastHeaders.get().getFirst("Idempotency-Key")).isNotBlank();
        status.set(404);
        store.delete(FILE_ID);
        status.set(409);
        assertThatThrownBy(() -> store.delete(FILE_ID)).isInstanceOfSatisfying(KycDocumentConflictException.class,
                e -> assertThat(e.getReason()).isEqualTo(KycDocumentConflictException.LEGAL_HOLD));
        status.set(503);
        assertThatThrownBy(() -> store.delete(FILE_ID)).isInstanceOf(FileServiceUnavailableException.class);
    }

    @Test
    void everyCallSendsTheCorrelationIdOfTheRequest_andNoneOutsideOne() throws IOException {
        try (CorrelationIds.Scope ignored = CorrelationIds.open(CORRELATION_ID)) {
            callAll();
        }
        assertThat(correlationIds).hasSize(4).containsOnly(CORRELATION_ID);

        correlationIds.clear();
        callAll();
        assertThat(correlationIds).hasSize(4).containsOnlyNulls();
    }

    private void callAll() throws IOException {
        status.set(202);
        body.set("{\"fileId\":\"" + FILE_ID + "\",\"status\":\"PROCESSING\"}");
        store.store("seller-1", "key-1", "application/pdf", PDF.length, new ByteArrayInputStream(PDF));
        status.set(200);
        store.open(FILE_ID).body().close();
        status.set(204);
        body.set("");
        store.confirmAttached(FILE_ID);
        store.delete(FILE_ID);
    }

    @Test
    void noAnswer_isUnavailable() {
        server.stop(0);
        assertThatThrownBy(() -> store.confirmAttached(FILE_ID)).isInstanceOf(FileServiceUnavailableException.class);
        assertThatThrownBy(() -> store.open(FILE_ID)).isInstanceOf(FileServiceUnavailableException.class);
    }
}
