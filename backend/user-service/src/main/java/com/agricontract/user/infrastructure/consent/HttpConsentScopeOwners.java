package com.agricontract.user.infrastructure.consent;

import com.agricontract.eventing.correlation.CorrelationIds;
import com.agricontract.user.application.exception.DependencyUnavailableException;
import com.agricontract.user.application.port.ConsentScopeOwners;
import com.agricontract.user.domain.exception.ConsentNotFoundException;
import com.agricontract.user.domain.model.vo.ConsentScopeType;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.UUID;

/**
 * getRfqSummaryInternal (rfq-service) and getListingOwnerInternal (product-service), supplementary-services-api.yaml. No
 * contract-service read names the organizations of a contract yet, so a CONTRACT scope is answered as unavailable:
 * without an owner nobody can be allowed to share documents (#851).
 */
@Slf4j
@Component
public class HttpConsentScopeOwners implements ConsentScopeOwners {

    private final HttpClient client;
    private final URI productService;
    private final URI rfqService;
    private final String internalSecret;
    private final Duration readTimeout;
    private final ObjectMapper objectMapper;

    public HttpConsentScopeOwners(@Value("${product-service.url}") String productServiceUrl,
                                  @Value("${rfq-service.url}") String rfqServiceUrl,
                                  @Value("${service.internal-secret}") String internalSecret,
                                  @Value("${user.consent.scope-owner.connect-timeout:PT2S}") Duration connectTimeout,
                                  @Value("${user.consent.scope-owner.read-timeout:PT5S}") Duration readTimeout,
                                  ObjectMapper objectMapper) {
        this.client = HttpClient.newBuilder().connectTimeout(connectTimeout).version(HttpClient.Version.HTTP_1_1)
                .build();
        this.productService = base(productServiceUrl);
        this.rfqService = base(rfqServiceUrl);
        this.internalSecret = internalSecret;
        this.readTimeout = readTimeout;
        this.objectMapper = objectMapper;
    }

    private static URI base(String url) {
        return URI.create(url.endsWith("/") ? url : url + "/");
    }

    @Override
    public String ownerOrganizationId(ConsentScopeType scopeType, String scopeId) {
        return switch (scopeType) {
            case RFQ -> read("getRfqSummaryInternal",
                    rfqService.resolve("internal/v1/rfqs/" + scopeId + "/summary"), "buyerOrganizationId", scopeId);
            case LISTING -> read("getListingOwnerInternal",
                    productService.resolve("internal/v1/listings/" + scopeId + "/owner"), "sellerOrganizationId",
                    scopeId);
            case CONTRACT -> throw new DependencyUnavailableException(
                    "contract-service does not tell the organizations of a contract yet");
            case PLATFORM -> throw new IllegalArgumentException(
                    scopeType + " does not belong to an organization");
        };
    }

    private String read(String operation, URI uri, String field, String scopeId) {
        HttpRequest request = CorrelationIds.forward(HttpRequest.newBuilder(uri)).timeout(readTimeout)
                .header("X-Internal-Secret", internalSecret).GET().build();
        HttpResponse<String> response;
        try {
            response = client.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            log.warn("event=consent_scope_owner_unavailable operation={} reason={}", operation, e.getMessage());
            throw new DependencyUnavailableException(operation + " failed", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new DependencyUnavailableException(operation + " interrupted", e);
        }
        if (response.statusCode() == 404) {
            throw ConsentNotFoundException.scope(scopeId);
        }
        if (response.statusCode() != 200) {
            log.warn("event=consent_scope_owner_unexpected_status operation={} status={}", operation,
                    response.statusCode());
            throw new DependencyUnavailableException(operation + " answered " + response.statusCode());
        }
        try {
            return UUID.fromString(objectMapper.readTree(response.body()).path(field).asText()).toString();
        } catch (JsonProcessingException | IllegalArgumentException e) {
            log.warn("event=consent_scope_owner_invalid_answer operation={}", operation);
            throw new DependencyUnavailableException(operation + " answered without " + field, e);
        }
    }
}
