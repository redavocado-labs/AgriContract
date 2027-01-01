package com.agricontract.rfq.infrastructure.client;

import com.agricontract.rfq.application.exception.DependencyUnavailableException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.Optional;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * Service-to-service call (serviceAuth: X-Internal-Secret, never the gateway secret). 200 is an answer, 404 is
 * "not found" (empty); anything else, a timeout or a body that is not JSON is DependencyUnavailableException with a
 * category that quotes nothing from the remote side.
 */
public final class InternalHttp {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final RestClient client;
    private final String dependency;

    /** {@code builder} is the injected prototype bean: it carries the interceptor that forwards the correlationId. */
    public InternalHttp(RestClient.Builder builder, String dependency, String baseUrl, String secret,
                        int connectTimeoutMs, int readTimeoutMs) {
        if (secret == null || secret.isBlank()) {
            throw new IllegalArgumentException("SERVICE_INTERNAL_SECRET must be configured");
        }
        HttpClient transport = HttpClient.newBuilder().connectTimeout(Duration.ofMillis(connectTimeoutMs))
                .followRedirects(HttpClient.Redirect.NEVER).build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(transport);
        factory.setReadTimeout(Duration.ofMillis(readTimeoutMs));
        this.client = builder.requestFactory(factory).baseUrl(baseUrl)
                .defaultHeader("X-Internal-Secret", secret).build();
        this.dependency = dependency;
    }

    public Optional<JsonNode> get(String path, Object... uriVariables) {
        try {
            return client.get().uri(path, uriVariables).accept(MediaType.APPLICATION_JSON)
                    .exchange((request, response) -> read(response));
        } catch (DependencyUnavailableException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new DependencyUnavailableException(dependency, "TRANSPORT");
        }
    }

    public JsonNode post(String path, Object body) {
        try {
            return client.post().uri(path).contentType(MediaType.APPLICATION_JSON).accept(MediaType.APPLICATION_JSON)
                    .body(body).exchange((request, response) -> read(response))
                    .orElseThrow(() -> new DependencyUnavailableException(dependency, "HTTP_404"));
        } catch (DependencyUnavailableException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new DependencyUnavailableException(dependency, "TRANSPORT");
        }
    }

    private Optional<JsonNode> read(org.springframework.http.client.ClientHttpResponse response) throws IOException {
        int status = response.getStatusCode().value();
        if (status == 404) {
            return Optional.empty();
        }
        if (status != 200) {
            throw new DependencyUnavailableException(dependency, "HTTP_" + status);
        }
        try {
            JsonNode body = JSON.readTree(response.getBody());
            if (body == null || body.isMissingNode()) {
                throw new DependencyUnavailableException(dependency, "INVALID_RESPONSE");
            }
            return Optional.of(body);
        } catch (IOException e) {
            throw new DependencyUnavailableException(dependency, "INVALID_RESPONSE");
        }
    }

    public DependencyUnavailableException invalid() {
        return new DependencyUnavailableException(dependency, "INVALID_RESPONSE");
    }
}
