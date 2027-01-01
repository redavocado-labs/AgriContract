package com.agricontract.escrow.infrastructure.messaging;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.awaitility.Awaitility.await;

/** Reads dead letters where the service puts them (#258): the intake empties each .dlq into the dead_letter table. */
final class DeadLetterRows {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final String OLDEST = "SELECT dead_letter_id, body FROM dead_letter WHERE queue = ?"
            + " ORDER BY first_failed_at LIMIT 1";

    private DeadLetterRows() {
    }

    static void clear(JdbcTemplate jdbc) {
        jdbc.update("DELETE FROM dead_letter_action");
        jdbc.update("DELETE FROM dead_letter");
    }

    /** Waits for a dead letter of the queue, removes its row and returns the message body. */
    static JsonNode takeOne(JdbcTemplate jdbc, String queue) throws Exception {
        await().atMost(Duration.ofSeconds(20)).until(() -> !jdbc.queryForList(OLDEST, queue).isEmpty());
        Map<String, Object> row = jdbc.queryForMap(OLDEST, queue);
        jdbc.update("DELETE FROM dead_letter WHERE dead_letter_id = ?", row.get("dead_letter_id"));
        return JSON.readTree((byte[]) row.get("body"));
    }

    static void assertNone(JdbcTemplate jdbc, String queue) {
        await().during(Duration.ofMillis(500)).atMost(Duration.ofSeconds(2)).until(() -> {
            List<Map<String, Object>> rows = jdbc.queryForList(OLDEST, queue);
            return rows.isEmpty();
        });
    }
}
