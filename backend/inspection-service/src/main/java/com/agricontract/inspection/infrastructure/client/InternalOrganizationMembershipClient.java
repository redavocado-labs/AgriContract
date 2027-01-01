package com.agricontract.inspection.infrastructure.client;

import com.agricontract.eventing.correlation.CorrelationIds;
import com.agricontract.inspection.application.exception.Level2IntakeException;
import com.agricontract.inspection.application.port.OrganizationMemberships;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpMethod;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResponseErrorHandler;
import org.springframework.web.client.RestTemplate;

@Component
public class InternalOrganizationMembershipClient implements OrganizationMemberships {
    private final URI base;
    private final String secret;
    private final RestTemplate http;
    private final ObjectMapper mapper = new ObjectMapper().enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY);

    public InternalOrganizationMembershipClient(@Value("${inspection.user-service.base-url}") String base,
            @Value("${inspection.user-service.internal-secret}") String secret,
            @Value("${inspection.user-service.connect-timeout-ms}") int connectTimeout,
            @Value("${inspection.user-service.read-timeout-ms}") int readTimeout) {
        this.base = URI.create(base);
        if (!Set.of("http", "https").contains(this.base.getScheme()) || this.base.getHost() == null
                || secret == null || secret.isBlank() || connectTimeout <= 0 || readTimeout <= 0)
            throw new IllegalArgumentException("Invalid user-service configuration");
        this.secret = secret;
        var factory = new SimpleClientHttpRequestFactory() {
            @Override protected void prepareConnection(java.net.HttpURLConnection connection, String method) throws java.io.IOException {
                super.prepareConnection(connection, method);
                connection.setInstanceFollowRedirects(false);
            }
        };
        factory.setConnectTimeout(connectTimeout);
        factory.setReadTimeout(readTimeout);
        http = new RestTemplate(factory);
        http.getInterceptors().add((request, body, execution) -> {
            CorrelationIds.current().ifPresent(id -> request.getHeaders().set(CorrelationIds.HEADER, id));
            return execution.execute(request, body);
        });
        http.setErrorHandler(new ResponseErrorHandler() {
            @Override public boolean hasError(org.springframework.http.client.ClientHttpResponse response) { return false; }
            @Override public void handleError(org.springframework.http.client.ClientHttpResponse response) {}
        });
    }

    @Override public Optional<Membership> find(String userId) {
        String id = UUID.fromString(userId).toString();
        try {
            return http.execute(base.resolve("/internal/v1/organizations/members/" + id), HttpMethod.GET,
                    request -> request.getHeaders().set("X-Internal-Secret", secret), response -> {
                        if (response.getStatusCode().value() == 404) return Optional.empty();
                        if (response.getStatusCode().value() != 200) throw new IllegalStateException();
                        byte[] bytes = response.getBody().readNBytes(16385);
                        if (bytes.length > 16384) throw new IllegalStateException();
                        var json = mapper.readTree(bytes);
                        if (json == null || !json.isObject() || !json.path("userId").isTextual()
                                || !id.equals(UUID.fromString(json.path("userId").textValue()).toString())
                                || !json.path("organizationId").isTextual() || !json.path("suspended").isBoolean()
                                || !Set.of("BUYER", "SELLER").contains(json.path("tradingRole").asText())
                                || !Set.of("PENDING_REVIEW", "VERIFIED", "REJECTED", "SUSPENDED").contains(json.path("organizationStatus").asText())
                                || !json.path("permissions").isArray()) throw new IllegalStateException();
                        for (var permission : json.path("permissions"))
                            if (!permission.isTextual() || !Set.of("TRADE", "SIGN", "ADMINISTER").contains(permission.textValue()))
                                throw new IllegalStateException();
                        return Optional.of(new Membership(UUID.fromString(json.path("organizationId").textValue()).toString(),
                                json.path("suspended").booleanValue()));
                    });
        } catch (Exception failure) {
            throw new Level2IntakeException(503, "DEPENDENCY_UNAVAILABLE");
        }
    }
}
