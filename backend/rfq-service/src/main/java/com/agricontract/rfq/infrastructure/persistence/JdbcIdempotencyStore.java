package com.agricontract.rfq.infrastructure.persistence;

import com.agricontract.rfq.application.port.IdempotencyStore;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** INSERT IGNORE claims the key; a concurrent claim of the same key waits on the primary key, then sees the row. */
@Repository
public class JdbcIdempotencyStore implements IdempotencyStore {

    private final JdbcTemplate jdbc;

    public JdbcIdempotencyStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Outcome claim(UUID actorId, String operation, UUID key, String requestHash) {
        int inserted = jdbc.update("""
                INSERT IGNORE INTO idempotency_record (actor_id, operation, idempotency_key, request_hash)
                VALUES (?, ?, ?, ?)""", actorId.toString(), operation, key.toString(), requestHash);
        if (inserted == 1) {
            return Outcome.FIRST;
        }
        List<String> stored = jdbc.queryForList("""
                SELECT request_hash FROM idempotency_record
                 WHERE actor_id = ? AND operation = ? AND idempotency_key = ?""", String.class,
                actorId.toString(), operation, key.toString());
        return !stored.isEmpty() && stored.getFirst().equals(requestHash) ? Outcome.REPLAY : Outcome.CONFLICT;
    }

    @Override
    public void recordResult(UUID actorId, String operation, UUID key, String resultRef) {
        jdbc.update("""
                UPDATE idempotency_record SET result_ref = ?
                 WHERE actor_id = ? AND operation = ? AND idempotency_key = ?""",
                resultRef, actorId.toString(), operation, key.toString());
    }

    @Override
    public Optional<String> resultOf(UUID actorId, String operation, UUID key) {
        return jdbc.queryForList("""
                SELECT result_ref FROM idempotency_record
                 WHERE actor_id = ? AND operation = ? AND idempotency_key = ?""", String.class,
                actorId.toString(), operation, key.toString()).stream().filter(java.util.Objects::nonNull).findFirst();
    }
}
