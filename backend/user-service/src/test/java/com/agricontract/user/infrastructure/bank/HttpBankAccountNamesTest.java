package com.agricontract.user.infrastructure.bank;

import com.agricontract.user.application.exception.DependencyUnavailableException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// lookupBankAccountHolder against a local stub of bank-service, until #797 implements it.
class HttpBankAccountNamesTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    private HttpServer server;
    private HttpBankAccountNames names;
    private final AtomicReference<Integer> status = new AtomicReference<>(200);
    private final AtomicReference<String> answer = new AtomicReference<>("");
    private final AtomicReference<String> call = new AtomicReference<>();
    private final AtomicReference<String> secret = new AtomicReference<>();
    private final AtomicReference<JsonNode> request = new AtomicReference<>();

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            call.set(exchange.getRequestMethod() + " " + exchange.getRequestURI().getPath());
            secret.set(exchange.getRequestHeaders().getFirst("X-Internal-Secret"));
            request.set(JSON.readTree(exchange.getRequestBody().readAllBytes()));
            byte[] out = answer.get().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(status.get(), out.length == 0 ? -1 : out.length);
            if (out.length > 0) {
                exchange.getResponseBody().write(out);
            }
            exchange.close();
        });
        server.start();
        names = new HttpBankAccountNames(RestClient.builder(),
                "http://127.0.0.1:" + server.getAddress().getPort(), "svc-secret", JSON);
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void sendsTheAccountAndTheExpectedName_andReturnsTheHolder() {
        answer.set("{\"accountHolderName\":\"HTX CÀ PHÊ\"}");

        assertThat(names.holderOf("VCB", "0011234567", "HTX Cà phê")).contains("HTX CÀ PHÊ");

        assertThat(call.get()).isEqualTo("POST /internal/v1/bank/account-name-lookups");
        assertThat(secret.get()).isEqualTo("svc-secret");
        assertThat(request.get()).isEqualTo(JSON.createObjectNode().put("bankCode", "VCB")
                .put("accountNumber", "0011234567").put("expectedHolderName", "HTX Cà phê"));
    }

    @Test
    void theExpectedNameIsCutToTheContractsLength_andMayBeMissing() {
        answer.set("{\"accountHolderName\":\"A\"}");
        names.holderOf("VCB", "0011234567", "x".repeat(255));
        assertThat(request.get().get("expectedHolderName").asText()).hasSize(200);
        names.holderOf("VCB", "0011234567", null);
        assertThat(request.get().get("expectedHolderName").isNull()).isTrue();
    }

    @Test
    void unknownAccount_isEmpty() {
        status.set(404);
        answer.set("{\"code\":\"ACCOUNT_NOT_FOUND\",\"message\":\"no\"}");
        assertThat(names.holderOf("VCB", "0011234567", "A")).isEmpty();
    }

    // 404 without the code: bank-service has no such route yet (#797), which says nothing about the account
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {"404|{\"code\":\"NOT_FOUND\"}", "404|''", "401|{}", "500|oops", "200|{}",
            "200|not json", "200|{\"accountHolderName\":\" \"}"})
    void anyOtherAnswer_isTheBankBeingUnavailable(int code, String body) {
        status.set(code);
        answer.set(body);
        assertThatThrownBy(() -> names.holderOf("VCB", "0011234567", "A"))
                .isInstanceOf(DependencyUnavailableException.class);
    }

    @Test
    void noConnection_isTheBankBeingUnavailable() {
        server.stop(0);
        assertThatThrownBy(() -> names.holderOf("VCB", "0011234567", "A"))
                .isInstanceOf(DependencyUnavailableException.class);
    }
}
