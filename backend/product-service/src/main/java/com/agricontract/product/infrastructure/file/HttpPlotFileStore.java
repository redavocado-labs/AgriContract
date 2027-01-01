package com.agricontract.product.infrastructure.file;

import com.agricontract.eventing.correlation.CorrelationIds;
import com.agricontract.product.application.port.PlotFileStore;
import com.agricontract.product.common.exception.FileServiceUnavailableException;
import com.agricontract.product.common.exception.PlotFileInvalidException;
import com.agricontract.product.common.exception.PlotFileTooLargeException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * file-service storeOnBehalfOf and getFile over HTTP (supplementary-services-api.yaml, D60), the same call contract-service makes
 * for milestone evidence (D71): the raw body streamed through with its Content-Length, never buffered in memory.
 */
@Slf4j
@Component
public class HttpPlotFileStore implements PlotFileStore {

    private static final Pattern UUID_TEXT =
            Pattern.compile("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$");
    private static final Set<String> STATUSES = Set.of("PROCESSING", "READY", "FAILED");

    private final HttpClient client;
    private final URI baseUri;
    private final String internalSecret;
    private final Duration readTimeout;
    private final ObjectMapper objectMapper;

    public HttpPlotFileStore(@Value("${file-service.url}") String baseUrl,
                             @Value("${service.internal-secret}") String internalSecret,
                             @Value("${file-service.connect-timeout:PT5S}") Duration connectTimeout,
                             @Value("${file-service.read-timeout:PT60S}") Duration readTimeout,
                             ObjectMapper objectMapper) {
        this.client = HttpClient.newBuilder().connectTimeout(connectTimeout).version(HttpClient.Version.HTTP_1_1)
                .build();
        this.baseUri = URI.create(baseUrl.endsWith("/") ? baseUrl : baseUrl + "/");
        this.internalSecret = internalSecret;
        this.readTimeout = readTimeout;
        this.objectMapper = objectMapper;
    }

    @Override
    public StoredFile store(String actingUserId, String idempotencyKey, String contentType, long contentLength,
                            InputStream body) {
        HttpRequest request = CorrelationIds.forward(HttpRequest.newBuilder(baseUri.resolve("internal/v1/files")))
                .timeout(readTimeout)
                .header("X-Internal-Secret", internalSecret)
                .header("X-Acting-User-Id", actingUserId)
                .header("Idempotency-Key", idempotencyKey)
                .header("Content-Type", contentType)
                .POST(HttpRequest.BodyPublishers.fromPublisher(HttpRequest.BodyPublishers.ofInputStream(() -> body),
                        contentLength))
                .build();
        HttpResponse<String> response;
        try {
            response = client.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            log.warn("event=file_service_unavailable operation=storeOnBehalfOf reason={}", e.getMessage());
            throw new FileServiceUnavailableException();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new FileServiceUnavailableException();
        }
        int status = response.statusCode();
        if (status == 202) {
            return parse(response.body());
        }
        if (status == 413) {
            throw new PlotFileTooLargeException();
        }
        if (status == 400) {
            throw new PlotFileInvalidException("The file was refused: check its type (JPEG, PNG or PDF) and length");
        }
        // a 5xx is file-service being down; anything else is a broken contract, but neither stored a file the seller
        // can rely on, and nothing was recorded here, so both are safe to retry with the same key
        log.warn("event=file_service_unexpected_status operation=storeOnBehalfOf status={}", status);
        throw new FileServiceUnavailableException();
    }

    @Override
    public FileContent open(String fileId) {
        HttpRequest request = CorrelationIds.forward(HttpRequest.newBuilder(
                        baseUri.resolve("internal/v1/files/" + fileId)))
                .timeout(readTimeout)
                .header("X-Internal-Secret", internalSecret)
                .GET()
                .build();
        HttpResponse<InputStream> response;
        try {
            response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
        } catch (IOException e) {
            log.warn("event=file_service_unavailable operation=getFile reason={}", e.getMessage());
            throw new FileServiceUnavailableException();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new FileServiceUnavailableException();
        }
        if (response.statusCode() != 200) {
            try (InputStream ignored = response.body()) {
                // only released: the body of a failed read is not logged
            } catch (IOException ignored) {
                // nothing to release
            }
            log.warn("event=file_service_unexpected_status operation=getFile status={}", response.statusCode());
            throw new FileServiceUnavailableException();
        }
        String contentType = response.headers().firstValue("Content-Type").orElse("application/octet-stream");
        long length = response.headers().firstValueAsLong("Content-Length").orElse(-1);
        return new FileContent(contentType, length, response.body());
    }

    private StoredFile parse(String body) {
        try {
            JsonNode json = objectMapper.readTree(body);
            String fileId = json.path("fileId").asText("");
            String status = json.path("status").asText("");
            if (!UUID_TEXT.matcher(fileId).matches() || !STATUSES.contains(status)) {
                throw new IllegalStateException("unexpected storeOnBehalfOf body");
            }
            return new StoredFile(fileId.toLowerCase(), status);
        } catch (IOException | IllegalStateException e) {
            log.error("event=file_service_store_unreadable");
            throw new FileServiceUnavailableException();
        }
    }
}
