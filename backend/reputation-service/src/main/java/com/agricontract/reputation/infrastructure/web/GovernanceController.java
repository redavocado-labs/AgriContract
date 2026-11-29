package com.agricontract.reputation.infrastructure.web;

import com.agricontract.reputation.application.port.GovernanceActionStore;
import com.agricontract.reputation.application.usecase.ManageGovernanceActions;
import com.agricontract.reputation.application.usecase.ManageGovernanceActions.Actor;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class GovernanceController {
    private final ManageGovernanceActions actions;
    public GovernanceController(ManageGovernanceActions actions) { this.actions = actions; }

    public record ActionResponse(UUID actionId, String actionType, UUID lockEntryId, UUID targetUserId,
                                 UUID buyerId, UUID sellerId, String reason, UUID proposedBy,
                                 Instant proposedAt, String status, UUID decidedBy, Instant decidedAt,
                                 String decisionNote) {
        static ActionResponse from(GovernanceActionStore.Action a) {
            return new ActionResponse(a.id(), a.type(), a.lock() == null ? null : a.lock().entryId(),
                    a.lock() == null ? null : a.lock().userId(), a.pair() == null ? null : a.pair().buyerId(),
                    a.pair() == null ? null : a.pair().sellerId(), a.reason(), a.proposer(), a.proposedAt(),
                    a.status(), a.decidedBy(), a.decidedAt(), a.decisionNote());
        }
    }
    public record PageResponse<T>(List<T> content, int page, int size, long totalElements) {}

    @PostMapping("/api/v1/admin/reputation/actions/propose")
    public ResponseEntity<ActionResponse> propose(@RequestHeader("Idempotency-Key") String key,
                                                   @RequestBody JsonNode body) {
        UUID id = uuid(key);
        if (body == null || !body.isObject()) throw new IllegalArgumentException("Invalid proposal");
        String type = value(body, "actionType");
        String reason = bounded(value(body, "reason"));
        GovernanceActionStore.Action result;
        if ("UNLOCK_EARLY".equals(type) && keys(body).equals(Set.of("actionType", "lockEntryId", "reason"))) {
            result = actions.proposeUnlock(actor(), id, uuid(value(body, "lockEntryId")), reason);
        } else if ("CLEAR_ELEVATED_RISK".equals(type)
                && keys(body).equals(Set.of("actionType", "buyerId", "sellerId", "reason"))) {
            result = actions.proposeClear(actor(), id, uuid(value(body, "buyerId")),
                    uuid(value(body, "sellerId")), reason);
        } else throw new IllegalArgumentException("Invalid action target");
        return ResponseEntity.status(HttpStatus.CREATED).body(ActionResponse.from(result));
    }

    @PostMapping("/api/v1/admin/reputation/actions/{actionId}/approve")
    public ResponseEntity<Void> approve(@PathVariable String actionId, @RequestHeader("Idempotency-Key") String key,
                                        @RequestBody JsonNode body) {
        uuid(key);
        actions.approve(actor(), uuid(actionId), note(body));
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/api/v1/admin/reputation/actions/{actionId}/reject")
    public ResponseEntity<Void> reject(@PathVariable String actionId, @RequestHeader("Idempotency-Key") String key,
                                       @RequestBody JsonNode body) {
        uuid(key);
        actions.reject(actor(), uuid(actionId), note(body));
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/api/v1/admin/reputation/actions")
    public PageResponse<ActionResponse> listActions(@RequestParam(required = false) String status,
            @RequestParam(defaultValue = "false") boolean mine, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        var result = actions.listActions(actor(), status, mine, page, size);
        return new PageResponse<>(result.content().stream().map(ActionResponse::from).toList(),
                result.page(), result.size(), result.totalElements());
    }

    @GetMapping("/api/v1/admin/reputation/locks")
    public PageResponse<GovernanceActionStore.ActiveLock> listLocks(@RequestParam(required = false) String userId,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        var result = actions.listLocks(actor(), userId == null ? null : uuid(userId), page, size);
        return new PageResponse<>(result.content(), result.page(), result.size(), result.totalElements());
    }

    @GetMapping("/api/v1/admin/reputation/elevated-risk-pairs")
    public PageResponse<com.agricontract.reputation.application.port.PairRiskState.Pair> listPairs(
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        var result = actions.listPairs(actor(), page, size);
        return new PageResponse<>(result.content(), result.page(), result.size(), result.totalElements());
    }

    private static Actor actor() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof UUID id)) throw new SecurityException("No trusted actor");
        return new Actor(id, auth.getAuthorities().stream().map(a -> a.getAuthority())
                .filter(a -> a.startsWith("ROLE_")).map(a -> a.substring(5)).toList());
    }
    private static String note(JsonNode body) {
        if (body == null || !body.isObject() || !keys(body).equals(Set.of("note")))
            throw new IllegalArgumentException("Invalid decision note");
        return bounded(value(body, "note"));
    }
    private static String value(JsonNode body, String name) {
        JsonNode value = body.get(name);
        if (value == null || !value.isTextual()) throw new IllegalArgumentException("Invalid " + name);
        return value.textValue();
    }
    private static String bounded(String value) {
        if (value.isBlank() || value.length() > 1000) throw new IllegalArgumentException("Text required (1..1000)");
        return value;
    }
    private static Set<String> keys(JsonNode body) {
        var keys = new java.util.HashSet<String>();
        body.fieldNames().forEachRemaining(keys::add);
        return keys;
    }
    private static UUID uuid(String value) {
        try {
            UUID id = UUID.fromString(value);
            if (!id.toString().equalsIgnoreCase(value)) throw new IllegalArgumentException();
            return id;
        } catch (RuntimeException invalid) { throw new IllegalArgumentException("Invalid UUID"); }
    }
}
