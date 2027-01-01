package com.agricontract.user.infrastructure.file;

import com.agricontract.eventing.correlation.CorrelationIds;
import com.agricontract.user.application.exception.FileServiceUnavailableException;
import com.agricontract.user.application.exception.KycFileInvalidException;
import com.agricontract.user.application.exception.KycFileTooLargeException;
import com.agricontract.user.application.port.KycFileStore;
import com.agricontract.user.domain.exception.KycDocumentConflictException;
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
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * file-service over HTTP for KYC documents (supplementary-services-api.yaml storeOnBehalfOf, confirmAttached, getFile,
 * deleteFile), as product-service and contract-service call it. The upload is streamed through with its
 * Content-Length, never buffered. Any answer outside an operation's contract is file-service unavailable: nothing was
 * recorded here, so the caller may retry with the same key.
 */
@Slf4j
@Component
public class HttpKycFileStore implements KycFileStore {

    private static final Pattern UUID_TEXT =
            Pattern.compile("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$");
    private static final Set<String> STATUSES = Set.of("PROCESSING", "READY", "FAILED");

    private final HttpClient client;
    private final URI baseUri;
    private final String internalSecret;
    private final Duration readTimeout;
    private final ObjectMapper objectMapper;

    public HttpKycFileStore(@Value("${file-service.url}") String baseUrl,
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
        HttpResponse<String> response = send(request, "storeOnBehalfOf");
        return switch (response.statusCode()) {
            case 202 -> parseStored(response.body());
            case 413 -> throw new KycFileTooLargeException();
            case 400 -> throw new KycFileInvalidException(
                    "The file was refused: check its type (JPEG, PNG or PDF) and length");
            default -> throw unexpected("storeOnBehalfOf", response.statusCode());
        };
    }

    @Override
    public void confirmAttached(String fileId) {
        HttpRequest request = CorrelationIds.forward(HttpRequest.newBuilder(
                        baseUri.resolve("internal/v1/files/" + fileId + "/confirm-attached")))
                .timeout(readTimeout)
                .header("X-Internal-Secret", internalSecret)
                .header("Idempotency-Key", stableKey("confirm-attached", fileId))
                .POST(HttpRequest.BodyPublishers.noBody())
                .build();
        int status = send(request, "confirmAttached").statusCode();
        // 409 FILE_FAILED: a file rejected by the scan cannot be attached; it stays a FAILED document
        if (status != 204 && status != 409) {
            throw unexpected("confirmAttached", status);
        }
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
            throw new FileServiceUnavailableException("file-service getFile failed", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new FileServiceUnavailableException("file-service getFile interrupted", e);
        }
        if (response.statusCode() != 200) {
            try (InputStream ignored = response.body()) {
                // only released: the body of a failed read is not logged
            } catch (IOException ignored) {
                // nothing to release
            }
            // 404 for a document recorded READY here is file-service out of step with us, not a missing document
            throw unexpected("getFile", response.statusCode());
        }
        String contentType = response.headers().firstValue("Content-Type").orElse("application/octet-stream");
        long length = response.headers().firstValueAsLong("Content-Length").orElse(-1);
        return new FileContent(contentType, length, response.body());
    }

    @Override
    public void delete(String fileId) {
        HttpRequest request = CorrelationIds.forward(HttpRequest.newBuilder(
                        baseUri.resolve("internal/v1/files/" + fileId)))
                .timeout(readTimeout)
                .header("X-Internal-Secret", internalSecret)
                .header("Idempotency-Key", stableKey("delete", fileId))
                .DELETE()
                .build();
        int status = send(request, "deleteFile").statusCode();
        switch (status) {
            // 404: already gone (or never stored); the document is removed all the same
            case 204, 404 -> {
            }
            case 409 -> throw new KycDocumentConflictException(KycDocumentConflictException.LEGAL_HOLD,
                    "The document is under legal hold and cannot be removed");
            default -> throw unexpected("deleteFile", status);
        }
    }

    // One key per operation and file: every retry sends the same one.
    private static String stableKey(String operation, String fileId) {
        return UUID.nameUUIDFromBytes((operation + ":" + fileId).getBytes(StandardCharsets.UTF_8)).toString();
    }

    private HttpResponse<String> send(HttpRequest request, String operation) {
        try {
            return client.send(request, HttpResponse.BodyHandlers.ofString());
        } catch (IOException e) {
            log.warn("event=file_service_unavailable operation={} reason={}", operation, e.getMessage());
            throw new FileServiceUnavailableException("file-service " + operation + " failed", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new FileServiceUnavailableException("file-service " + operation + " interrupted", e);
        }
    }

    private static FileServiceUnavailableException unexpected(String operation, int status) {
        log.warn("event=file_service_unexpected_status operation={} status={}", operation, status);
        return new FileServiceUnavailableException("file-service " + operation + " answered " + status);
    }

    private StoredFile parseStored(String body) {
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
            throw new FileServiceUnavailableException("file-service answered an unreadable body", e);
        }
    }
}
