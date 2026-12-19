package com.agricontract.rfq.infrastructure.persistence;

import com.agricontract.rfq.application.port.ProcessedEvents;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/** processed_event of java-eventing, keyed by (consumer_name, event_id). */
@Repository
public class JdbcProcessedEvents implements ProcessedEvents {

    private final JdbcTemplate jdbc;

    public JdbcProcessedEvents(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean markProcessed(String consumer, UUID eventId, String eventType) {
        return jdbc.update("INSERT IGNORE INTO processed_event (consumer_name, event_id, event_type) VALUES (?, ?, ?)",
                consumer, eventId.toString(), eventType) == 1;
    }

    @Override
    public boolean isProcessed(String consumer, UUID eventId) {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM processed_event WHERE consumer_name = ? AND event_id = ?", Integer.class,
                consumer, eventId.toString());
        return count != null && count > 0;
    }
}
