package com.agricontract.inspection.infrastructure.persistence;

import com.agricontract.inspection.application.port.ProcessedEvents;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Repository
@RequiredArgsConstructor
public class JdbcProcessedEvents implements ProcessedEvents {
    private static final String CONSUMER_NAME = "inspection.level1_5_requested";
    private final JdbcTemplate jdbc;

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean claim(UUID eventId, String eventType) {
        return jdbc.update("INSERT IGNORE INTO processed_event (consumer_name, event_id, event_type) VALUES (?, ?, ?)",
                CONSUMER_NAME, eventId.toString(), eventType) == 1;
    }
}
