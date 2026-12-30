package com.agricontract.eventing.deadletter;

import com.agricontract.web.error.ApiException;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Set;
import java.util.UUID;

/**
 * The four operations under /api/v1/admin/dlq/{service} (supplementary-services-api.yaml). The service's security
 * chain authenticates the caller and lets OPERATOR and ADMIN through; the role of each operation is checked here, so
 * that no service can open one of them wider.
 */
@RestController
@RequestMapping("/api/v1/admin/dlq/{service}/messages")
@RequiredArgsConstructor
public class DeadLetterController {

    private static final String OPERATOR = "OPERATOR";
    private static final String ADMIN = "ADMIN";
    private static final int REASON_MIN = 10;
    private static final int REASON_MAX = 500;

    private final DeadLetters deadLetters;
    private final DeadLetterQueues queues;

    @GetMapping
    public DeadLetterPage listDeadLetters(HttpServletRequest request, @PathVariable("service") String service,
                                          @RequestParam(name = "status", required = false) DeadLetterStatus status,
                                          @RequestParam(name = "queue", required = false) String queue,
                                          @RequestParam(name = "page", defaultValue = "0") int page,
                                          @RequestParam(name = "size", defaultValue = "20") int size) {
        requireRole(request, OPERATOR, ADMIN);
        requireThisService(service);
        if (page < 0 || size < 1 || size > 100 || (queue != null && queue.length() > 200)) {
            throw invalid("page must be at least 0, size 1 to 100 and queue at most 200 characters");
        }
        return deadLetters.page(status, queue, page, size);
    }

    @PostMapping("/{deadLetterId}/replay")
    public DeadLetterView replayDeadLetter(HttpServletRequest request, @PathVariable("service") String service,
                                           @PathVariable("deadLetterId") UUID deadLetterId,
                                           @RequestHeader("Idempotency-Key") UUID idempotencyKey,
                                           @RequestBody JsonNode body) {
        return deadLetters.replay(command(request, service, OPERATOR, deadLetterId, idempotencyKey, body,
                Set.of("reason")));
    }

    @PostMapping("/{deadLetterId}/decision")
    public DeadLetterView decideDeadLetterReplay(HttpServletRequest request, @PathVariable("service") String service,
                                                 @PathVariable("deadLetterId") UUID deadLetterId,
                                                 @RequestHeader("Idempotency-Key") UUID idempotencyKey,
                                                 @RequestBody JsonNode body) {
        DeadLetters.Command command = command(request, service, ADMIN, deadLetterId, idempotencyKey, body,
                Set.of("approve", "reason"));
        if (!body.path("approve").isBoolean()) {
            throw invalid("approve must be true or false");
        }
        return deadLetters.decide(command, body.get("approve").booleanValue());
    }

    @PostMapping("/{deadLetterId}/park")
    public DeadLetterView parkDeadLetter(HttpServletRequest request, @PathVariable("service") String service,
                                         @PathVariable("deadLetterId") UUID deadLetterId,
                                         @RequestHeader("Idempotency-Key") UUID idempotencyKey,
                                         @RequestBody JsonNode body) {
        return deadLetters.park(command(request, service, OPERATOR, deadLetterId, idempotencyKey, body,
                Set.of("reason")));
    }

    private DeadLetters.Command command(HttpServletRequest request, String service, String role, UUID deadLetterId,
                                        UUID idempotencyKey, JsonNode body, Set<String> fields) {
        requireRole(request, role);
        requireThisService(service);
        // The schemas are additionalProperties: false, whatever the service's ObjectMapper accepts.
        body.fieldNames().forEachRemaining(name -> {
            if (!fields.contains(name)) {
                throw invalid("The body has an unknown field");
            }
        });
        String reason = body.path("reason").isTextual() ? body.get("reason").textValue().strip() : "";
        int length = reason.codePointCount(0, reason.length());
        if (length < REASON_MIN || length > REASON_MAX) {
            throw invalid("reason must be " + REASON_MIN + " to " + REASON_MAX + " characters");
        }
        return new DeadLetters.Command(deadLetterId.toString(), actorId(request), role, idempotencyKey.toString(),
                reason);
    }

    private static void requireRole(HttpServletRequest request, String... allowed) {
        for (String role : allowed) {
            if (request.isUserInRole(role)) {
                return;
            }
        }
        throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "Forbidden");
    }

    private void requireThisService(String service) {
        if (!queues.service().equals(service)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "NOT_FOUND", "Not a queue owner served here");
        }
    }

    /** Normalized: the proposer and the approver are compared as text. */
    private static String actorId(HttpServletRequest request) {
        try {
            return UUID.fromString(request.getUserPrincipal().getName()).toString();
        } catch (IllegalArgumentException e) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "UNAUTHORIZED", "Unauthorized");
        }
    }

    private static ApiException invalid(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_FAILED", message);
    }
}
