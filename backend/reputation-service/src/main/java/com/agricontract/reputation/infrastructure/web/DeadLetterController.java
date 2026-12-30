package com.agricontract.reputation.infrastructure.web;

import com.agricontract.reputation.infrastructure.persistence.DeadLetterOperations;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/dlq/reputation/messages")
public class DeadLetterController {
    private final DeadLetterOperations operations;
    public DeadLetterController(DeadLetterOperations operations) { this.operations = operations; }

    @GetMapping
    public DeadLetterOperations.Page list(@RequestParam(required = false) String status,
            @RequestParam(required = false) String queue, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return operations.list(status, queue, page, size);
    }

    @PostMapping("/{id}/replay")
    public DeadLetterOperations.DeadLetter replay(@PathVariable String id, @RequestHeader("Idempotency-Key") String key,
            @RequestBody JsonNode body) {
        return operations.execute(actor(), uuid(key), uuid(id), "REPLAY", reason(body, false), null);
    }

    @PostMapping("/{id}/decision")
    public DeadLetterOperations.DeadLetter decide(@PathVariable String id, @RequestHeader("Idempotency-Key") String key,
            @RequestBody JsonNode body) {
        String reason = reason(body, true);
        if (!body.get("approve").isBoolean()) throw new IllegalArgumentException();
        return operations.execute(actor(), uuid(key), uuid(id), "DECISION", reason, body.get("approve").booleanValue());
    }

    @PostMapping("/{id}/park")
    public DeadLetterOperations.DeadLetter park(@PathVariable String id, @RequestHeader("Idempotency-Key") String key,
            @RequestBody JsonNode body) {
        return operations.execute(actor(), uuid(key), uuid(id), "PARK", reason(body, false), null);
    }

    private static String reason(JsonNode body, boolean decision) {
        if (body == null || !body.isObject()) throw new IllegalArgumentException();
        Set<String> names = new HashSet<>(); body.fieldNames().forEachRemaining(names::add);
        if (!names.equals(decision ? Set.of("reason", "approve") : Set.of("reason")) || !body.path("reason").isTextual())
            throw new IllegalArgumentException();
        String value = body.get("reason").textValue();
        int length = value.codePointCount(0, value.length());
        if (value.isBlank() || length < 10 || length > 500) throw new IllegalArgumentException();
        return value;
    }
    private static UUID actor() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof UUID id)) throw new SecurityException();
        return id;
    }
    private static UUID uuid(String value) {
        UUID id = UUID.fromString(value);
        if (!id.toString().equalsIgnoreCase(value)) throw new IllegalArgumentException();
        return id;
    }
}
