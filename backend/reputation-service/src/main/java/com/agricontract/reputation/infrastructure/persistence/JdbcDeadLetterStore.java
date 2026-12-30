package com.agricontract.reputation.infrastructure.persistence;

import com.agricontract.eventing.EventEnvelope;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** The transaction commits before the listener returns and RabbitMQ acknowledges its delivery. */
@Repository
public class JdbcDeadLetterStore {
    private final JdbcTemplate jdbc;

    public JdbcDeadLetterStore(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Transactional
    public void ingest(String queue, String routingKey, byte[] body, byte[] headers, EventEnvelope event) {
        String eventId = event == null ? null : event.eventId().toString();
        String id = UUID.randomUUID().toString();
        Instant now = Instant.now();
        try {
            jdbc.update("""
                    INSERT INTO dead_letter (dead_letter_id, queue, original_routing_key, event_id,
                        event_type, correlation_id, occurred_at, body, headers, status, failure_count,
                        first_failed_at, last_failed_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 'OPEN', 1, ?, ?)
                    """, id, queue, routingKey, eventId, event == null ? null : event.eventType(),
                    event == null ? null : event.correlationId(),
                    event == null ? null : event.occurredAt().toString(), body, headers,
                    Timestamp.from(now), Timestamp.from(now));
            return;
        } catch (DuplicateKeyException duplicate) {
            if (eventId == null) throw duplicate;
        }
        // Row lock serializes ingestion with replay and makes redelivery after commit a no-op.
        var records = jdbc.query("SELECT dead_letter_id, status FROM dead_letter WHERE queue=? AND event_id=? FOR UPDATE",
                (rs, row) -> new Record(rs.getString(1), rs.getString(2)), queue, eventId);
        if (records.size() != 1) throw new IllegalStateException("Dead letter identity conflict");
        Record record = records.getFirst();
        if ("REPLAYED".equals(record.status())) {
            jdbc.update("UPDATE dead_letter SET status='OPEN', failure_count=failure_count+1, last_failed_at=?, "
                    + "proposed_by=NULL, proposed_at=NULL, last_reason='Replay failed again' WHERE dead_letter_id=?", Timestamp.from(now), record.id());
            jdbc.update("INSERT INTO dead_letter_action (action_id, dead_letter_id, action_type, actor_id, actor_role, event_id, reason, created_at) "
                    + "VALUES (?, ?, 'FAILED_AGAIN', NULL, 'SYSTEM', ?, 'Replay failed again', ?)",
                    UUID.randomUUID().toString(), record.id(), eventId, Timestamp.from(now));
        }
    }

    private record Record(String id, String status) { }
}
