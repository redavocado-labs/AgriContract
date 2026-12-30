package com.agricontract.eventing.deadletter;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * SQL on dead_letter and dead_letter_action (db/eventing/V2__create_dead_letter_tables.sql). Every method runs in the
 * caller's transaction. Times go through LocalDateTime in UTC, which the driver stores as they are, whatever the time
 * zone of the JVM or the connection.
 */
class DeadLetterStore {

    private static final String SUMMARY = """
            SELECT d.*, (SELECT a.reason FROM dead_letter_action a WHERE a.dead_letter_id = d.dead_letter_id
                         AND a.reason IS NOT NULL ORDER BY a.id DESC LIMIT 1) AS last_reason
            FROM dead_letter d""";

    private final JdbcTemplate jdbc;
    private final DeadLetterQueues queues;

    DeadLetterStore(JdbcTemplate jdbc, DeadLetterQueues queues) {
        this.jdbc = jdbc;
        this.queues = queues;
    }

    record Recorded(String deadLetterId, boolean failedAgain) {
    }

    record Stored(DeadLetterView view, byte[] body, String properties) {
    }

    record RecordedAction(String action, String actorId, String reason) {
    }

    /** Inserts the message, or counts one more failure of the same (queue, eventId); REPLAYED then reopens as OPEN. */
    Recorded record(DeadMessage message) {
        String newId = UUID.randomUUID().toString();
        LocalDateTime failedAt = utc(message.failedAt());
        jdbc.update("""
                        INSERT INTO dead_letter (dead_letter_id, queue, original_routing_key, event_id, event_type,
                            correlation_id, occurred_at, body, properties, status, failure_count, first_failed_at,
                            last_failed_at)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 'OPEN', 1, ?, ?)
                        ON DUPLICATE KEY UPDATE status = IF(status = 'REPLAYED', 'OPEN', status),
                            failure_count = failure_count + 1, last_failed_at = VALUES(last_failed_at)""",
                newId, message.queue(), message.originalRoutingKey(), message.eventId(), message.eventType(),
                message.correlationId(), message.occurredAt(), message.body(), message.properties(), failedAt,
                failedAt);
        if (message.eventId() == null) {
            return new Recorded(newId, false);
        }
        String id = jdbc.queryForObject("SELECT dead_letter_id FROM dead_letter WHERE queue = ? AND event_id = ?",
                String.class, message.queue(), message.eventId());
        return new Recorded(id, !newId.equals(id));
    }

    /** Newest failure first. */
    DeadLetterPage page(DeadLetterStatus status, String queue, int page, int size) {
        List<Object> filters = new ArrayList<>();
        String where = " WHERE 1 = 1";
        if (status != null) {
            where += " AND d.status = ?";
            filters.add(status.name());
        }
        if (queue != null) {
            where += " AND d.queue = ?";
            filters.add(queue);
        }
        long total = jdbc.queryForObject("SELECT COUNT(*) FROM dead_letter d" + where, Long.class, filters.toArray());
        filters.add(size);
        filters.add((long) page * size);
        List<DeadLetterView> content = jdbc.query(SUMMARY + where
                + " ORDER BY d.last_failed_at DESC, d.dead_letter_id LIMIT ? OFFSET ?", view(), filters.toArray());
        return new DeadLetterPage(content, page, size, total, (int) ((total + size - 1) / size));
    }

    /** Reads the row and locks it until the transaction ends. */
    Optional<Stored> lock(String deadLetterId) {
        // Locked first, read after: a snapshot taken before the wait would miss what the last holder committed.
        jdbc.queryForList("SELECT 1 FROM dead_letter WHERE dead_letter_id = ? FOR UPDATE", deadLetterId);
        return jdbc.query(SUMMARY + " WHERE d.dead_letter_id = ?", (rs, row) -> new Stored(
                view().mapRow(rs, row), rs.getBytes("body"), rs.getString("properties")), deadLetterId)
                .stream().findFirst();
    }

    /** Pending proposals of this staff member, as {deadLetterId, eventId}, locked until the transaction ends. */
    List<String[]> lockProposalsOf(String userId) {
        return jdbc.query("SELECT dead_letter_id, event_id FROM dead_letter WHERE status = 'PROPOSED'"
                        + " AND proposed_by = ? FOR UPDATE",
                (rs, row) -> new String[] {rs.getString(1), rs.getString(2)}, userId);
    }

    /** The status after this action, and its row in the append-only trail. actorId null: the service itself. */
    void apply(DeadLetterAction action, String deadLetterId, String eventId, String actorId, String actorRole,
               String reason, String idempotencyKey) {
        LocalDateTime now = utc(Instant.now());
        if (action.next() != null) {
            boolean proposed = action == DeadLetterAction.PROPOSED;
            jdbc.update("UPDATE dead_letter SET status = ?, proposed_by = ?, proposed_at = ? WHERE dead_letter_id = ?",
                    action.next().name(), proposed ? actorId : null, proposed ? now : null, deadLetterId);
        }
        jdbc.update("""
                        INSERT INTO dead_letter_action (dead_letter_id, action, event_id, actor_id, actor_role, reason,
                            idempotency_key, created_at)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?)""",
                deadLetterId, action.name(), eventId, actorId, actorRole, reason, idempotencyKey, now);
    }

    Optional<RecordedAction> actionByKey(String deadLetterId, String idempotencyKey) {
        return jdbc.query("SELECT action, actor_id, reason FROM dead_letter_action WHERE dead_letter_id = ?"
                        + " AND idempotency_key = ?",
                (rs, row) -> new RecordedAction(rs.getString(1), rs.getString(2), rs.getString(3)),
                deadLetterId, idempotencyKey).stream().findFirst();
    }

    /** Rows that wait for staff. */
    long countWaiting() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM dead_letter WHERE status IN ('OPEN', 'PROPOSED')",
                Long.class);
    }

    private RowMapper<DeadLetterView> view() {
        return (rs, row) -> new DeadLetterView(rs.getString("dead_letter_id"), rs.getString("queue"),
                rs.getString("original_routing_key"), rs.getString("event_id"), rs.getString("event_type"),
                rs.getString("correlation_id"), rs.getString("occurred_at"),
                DeadLetterStatus.valueOf(rs.getString("status")), queues.needsApproval(rs.getString("queue")),
                rs.getInt("failure_count"), instant(rs, "first_failed_at"), instant(rs, "last_failed_at"),
                rs.getString("proposed_by"), instant(rs, "proposed_at"), rs.getString("last_reason"));
    }

    private static LocalDateTime utc(Instant instant) {
        return LocalDateTime.ofInstant(instant.truncatedTo(ChronoUnit.MILLIS), ZoneOffset.UTC);
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        LocalDateTime value = rs.getObject(column, LocalDateTime.class);
        return value == null ? null : value.toInstant(ZoneOffset.UTC);
    }
}
