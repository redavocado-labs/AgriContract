package com.agricontract.bank.infrastructure.web;

import com.agricontract.bank.application.dto.VerifierLockRequest;
import com.agricontract.bank.application.dto.VerifierLockRequest.Action;
import com.agricontract.bank.application.exception.VerifierRequestException;
import com.agricontract.bank.application.usecase.ChangeSystemLockUseCase;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectReader;
import com.fasterxml.jackson.databind.json.JsonMapper;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

import static com.agricontract.bank.application.exception.VerifierRequestException.Code.PAYLOAD_TOO_LARGE;
import static com.agricontract.bank.application.exception.VerifierRequestException.Code.VALIDATION_ERROR;
import static org.springframework.http.MediaType.APPLICATION_JSON_VALUE;

@RestController
@RequestMapping("/api/v1/security")
@RequiredArgsConstructor
public class EmergencyLockController {
    private static final int MAX_BODY_BYTES = 65_536;
    private static final Set<String> REQUEST_FIELDS = Set.of("keyId", "signedPayload", "signature");
    private static final Set<String> PAYLOAD_FIELDS = Set.of("action", "reason", "timestamp", "nonce");
    private static final Pattern UUID_FORMAT = Pattern.compile(
            "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}", Pattern.CASE_INSENSITIVE);
    private static final Pattern DATE_TIME = Pattern.compile(
            "\\d{4}-\\d{2}-\\d{2}[Tt]\\d{2}:\\d{2}:\\d{2}(?:\\.\\d{1,9})?(?:[Zz]|[+-]\\d{2}:\\d{2})");
    private static final Pattern BASE64_URL = Pattern.compile("[A-Za-z0-9_-]+");
    private static final ObjectReader JSON = JsonMapper.builder()
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .build().readerFor(JsonNode.class);

    private final ChangeSystemLockUseCase changeLock;

    @PostMapping(value = "/emergency-lock", consumes = APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void lock(HttpServletRequest request) throws IOException {
        changeLock.execute(Action.LOCK, readRequest(request));
    }

    @PostMapping(value = "/emergency-unlock", consumes = APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unlock(HttpServletRequest request) throws IOException {
        changeLock.execute(Action.UNLOCK, readRequest(request));
    }

    private static VerifierLockRequest readRequest(HttpServletRequest request) throws IOException {
        if (request.getContentLengthLong() > MAX_BODY_BYTES) {
            throw new VerifierRequestException(PAYLOAD_TOO_LARGE);
        }
        // Enforce the same limit when the request is chunked and has no Content-Length.
        byte[] body = request.getInputStream().readNBytes(MAX_BODY_BYTES + 1);
        if (body.length > MAX_BODY_BYTES) {
            throw new VerifierRequestException(PAYLOAD_TOO_LARGE);
        }

        JsonNode root;
        try {
            String utf8 = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(body)).toString();
            root = JSON.readValue(utf8);
        } catch (IOException e) {
            throw new VerifierRequestException(VALIDATION_ERROR);
        }

        requireFields(root, REQUEST_FIELDS);
        JsonNode payload = root.get("signedPayload");
        requireFields(payload, PAYLOAD_FIELDS);
        Map<String, String> strings = new HashMap<>();
        for (String name : PAYLOAD_FIELDS) {
            strings.put(name, requiredString(payload.get(name)));
        }

        String signature = requiredString(root.get("signature"));
        String timestamp = strings.get("timestamp");
        String nonce = strings.get("nonce");
        if (!BASE64_URL.matcher(signature).matches() || !DATE_TIME.matcher(timestamp).matches()
                || !UUID_FORMAT.matcher(nonce).matches()) {
            throw new VerifierRequestException(VALIDATION_ERROR);
        }
        try {
            return new VerifierLockRequest(requiredString(root.get("keyId")), Map.copyOf(strings), signature,
                    Action.valueOf(strings.get("action")), OffsetDateTime.parse(timestamp).toInstant(),
                    UUID.fromString(nonce));
        } catch (DateTimeParseException | IllegalArgumentException e) {
            throw new VerifierRequestException(VALIDATION_ERROR);
        }
    }

    private static void requireFields(JsonNode node, Set<String> fields) {
        if (node == null || !node.isObject() || node.size() != fields.size() || !fields.stream().allMatch(node::has)) {
            throw new VerifierRequestException(VALIDATION_ERROR);
        }
    }

    private static String requiredString(JsonNode node) {
        // UTF-8 input cannot encode lone surrogates, but JSON escapes can introduce them. RFC 8785 forbids them.
        if (!node.isTextual() || node.textValue().isEmpty()
                || !StandardCharsets.UTF_8.newEncoder().canEncode(node.textValue())) {
            throw new VerifierRequestException(VALIDATION_ERROR);
        }
        return node.textValue();
    }
}
