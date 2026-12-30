package com.agricontract.inspection.infrastructure.persistence;

import com.agricontract.inspection.infrastructure.messaging.DeadLetterPublisher;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DeadLetterOperations {
    public record DeadLetter(String deadLetterId, String queue, String originalRoutingKey, String eventId,
            String eventType, String correlationId, String occurredAt, String status, boolean approvalRequired,
            int failureCount, Instant firstFailedAt, Instant lastFailedAt, String proposedBy, Instant proposedAt,
            String lastReason) { }
    public record Page(List<DeadLetter> content, int page, int size, long totalElements, long totalPages) { }
    private record Stored(DeadLetter view, byte[] body, byte[] headers) { }
    public static class Conflict extends RuntimeException {
        private final String code;
        public Conflict(String code) { this.code = code; }
        public String code() { return code; }
    }
    public static class NotFound extends RuntimeException { }
    private final JdbcTemplate jdbc;
    private final DeadLetterPublisher publisher;
    private final ObjectMapper json;

    public DeadLetterOperations(JdbcTemplate jdbc, DeadLetterPublisher publisher, ObjectMapper json) {
        this.jdbc = jdbc; this.publisher = publisher; this.json = json;
    }

    public static boolean approvalRequired(String key) {
        return key.startsWith("remedy.") || key.startsWith("breach.") || key.equals("contract.terminated")
                || key.startsWith("bank.") || key.startsWith("escrow.") || key.equals("user.staff_account_changed");
    }

    public Page list(String status, String queue, int page, int size) {
        if (page < 0 || size < 1 || size > 100 || (queue != null && queue.length() > 200)
                || (status != null && !List.of("OPEN", "PROPOSED", "REPLAYED", "PARKED").contains(status)))
            throw new IllegalArgumentException();
        long count = jdbc.queryForObject("SELECT COUNT(*) FROM dead_letter WHERE (? IS NULL OR status=?) AND (? IS NULL OR queue=?)",
                Long.class, status, status, queue, queue);
        var content = jdbc.query("SELECT dead_letter_id, queue, original_routing_key, event_id, event_type, correlation_id, occurred_at, "
                        + "status, failure_count, first_failed_at, last_failed_at, proposed_by, proposed_at, last_reason FROM dead_letter "
                        + "WHERE (? IS NULL OR status=?) AND (? IS NULL OR queue=?) "
                        + "ORDER BY last_failed_at DESC, dead_letter_id DESC LIMIT ? OFFSET ?",
                (rs, n) -> view(rs), status, status, queue, queue, size, (long) page * size);
        return new Page(content, page, size, count, (count + size - 1) / size);
    }

    @Transactional
    public DeadLetter execute(UUID actor, UUID command, UUID id, String operation, String reason, Boolean approve) {
        String actorId = actor.toString(), idText = id.toString();
        try {
            jdbc.update("INSERT INTO dead_letter_command (command_id, dead_letter_id, actor_id, operation, reason, approved) VALUES (?, ?, ?, ?, ?, ?)",
                    command.toString(), idText, actorId, operation, reason, approve);
        } catch (DuplicateKeyException duplicate) {
            var commands = jdbc.queryForList("SELECT * FROM dead_letter_command WHERE command_id=? FOR UPDATE", command.toString());
            if (commands.size() != 1) throw new Conflict("DEAD_LETTER_STATE_CONFLICT");
            var previous = commands.getFirst();
            Object approved = previous.get("approved");
            Boolean previousApprove = approved == null ? null : approved instanceof Boolean b ? b : ((Number) approved).intValue() != 0;
            if (!idText.equals(previous.get("dead_letter_id")) || !actorId.equals(previous.get("actor_id"))
                    || !operation.equals(previous.get("operation")) || !reason.equals(previous.get("reason"))
                    || !java.util.Objects.equals(approve, previousApprove)) throw new Conflict("DEAD_LETTER_STATE_CONFLICT");
            try { return json.readValue((String) previous.get("result_json"), DeadLetter.class); }
            catch (Exception invalid) { throw new IllegalStateException("Invalid command receipt"); }
        }
        if (operation.equals("REPLAY")) {
            // The staff-lock handler holds the same mutex before enumerating pending proposals.
            jdbc.update("INSERT INTO dead_letter_proposer_mutex (user_id) VALUES (?) ON DUPLICATE KEY UPDATE user_id=user_id", actorId);
        }
        var found = jdbc.query("SELECT * FROM dead_letter WHERE dead_letter_id=? FOR UPDATE", (rs, n) ->
                new Stored(view(rs), rs.getBytes("body"), rs.getBytes("headers")), idText);
        if (found.isEmpty()) throw new NotFound();
        var stored = found.getFirst();
        var d = stored.view();
        if (!com.agricontract.inspection.infrastructure.config.AssignmentRabbitConfiguration.DLQS.contains(d.queue() + ".dlq"))
            throw stateConflict();
        String next, action, role;
        if (operation.equals("REPLAY")) {
            if (!List.of("OPEN", "PARKED").contains(d.status()) || d.eventId() == null) throw stateConflict();
            role = "OPERATOR";
            if (d.approvalRequired()) { next = "PROPOSED"; action = "PROPOSED"; }
            else { publisher.publish(d.queue(), d.originalRoutingKey(), stored.body(), stored.headers()); next = "REPLAYED"; action = "REPLAYED"; }
        } else if (operation.equals("DECISION")) {
            if (!d.status().equals("PROPOSED")) throw stateConflict();
            if (actorId.equals(d.proposedBy())) throw new Conflict("SAME_ACTOR");
            role = "ADMIN";
            if (Boolean.TRUE.equals(approve)) {
                publisher.publish(d.queue(), d.originalRoutingKey(), stored.body(), stored.headers());
                next = "REPLAYED"; action = "APPROVED";
            } else { next = "OPEN"; action = "REJECTED"; }
        } else if (operation.equals("PARK")) {
            if (!d.status().equals("OPEN")) throw stateConflict();
            role = "OPERATOR"; next = "PARKED"; action = "PARKED";
        } else throw new IllegalArgumentException();
        Timestamp now = Timestamp.from(Instant.now());
        jdbc.update("UPDATE dead_letter SET status=?, proposed_by=?, proposed_at=?, last_reason=? WHERE dead_letter_id=?",
                next, next.equals("PROPOSED") ? actorId : null, next.equals("PROPOSED") ? now : null, reason, idText);
        append(idText, action, actorId, role, d.eventId(), reason, now);
        if (action.equals("APPROVED")) append(idText, "REPLAYED", actorId, role, d.eventId(), reason, now);
        DeadLetter result = jdbc.queryForObject("SELECT * FROM dead_letter WHERE dead_letter_id=?", (rs, n) -> view(rs), idText);
        try {
            jdbc.update("UPDATE dead_letter_command SET result_json=? WHERE command_id=?", json.writeValueAsString(result), command.toString());
        } catch (com.fasterxml.jackson.core.JsonProcessingException invalid) { throw new IllegalStateException("Cannot store command receipt"); }
        return result;
    }

    private void append(String id, String action, String actor, String role, String event, String reason, Timestamp time) {
        jdbc.update("INSERT INTO dead_letter_action (action_id, dead_letter_id, action_type, actor_id, actor_role, event_id, reason, created_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                UUID.randomUUID().toString(), id, action, actor, role, event, reason, time);
    }
    private static Conflict stateConflict() { return new Conflict("DEAD_LETTER_STATE_CONFLICT"); }
    private static Instant instant(Timestamp value) { return value == null ? null : value.toInstant(); }
    private static DeadLetter view(ResultSet rs) throws SQLException {
        String key = rs.getString("original_routing_key");
        String queue = rs.getString("queue");
        String queueKey = queue.startsWith("inspection-svc.") ? queue.substring("inspection-svc.".length()) : queue;
        return new DeadLetter(rs.getString("dead_letter_id"), queue, key, rs.getString("event_id"),
                rs.getString("event_type"), rs.getString("correlation_id"), rs.getString("occurred_at"), rs.getString("status"),
                approvalRequired(key) || approvalRequired(queueKey), rs.getInt("failure_count"), instant(rs.getTimestamp("first_failed_at")),
                instant(rs.getTimestamp("last_failed_at")), rs.getString("proposed_by"), instant(rs.getTimestamp("proposed_at")),
                rs.getString("last_reason"));
    }
}
