package com.agricontract.eventing.outbox;

import com.agricontract.eventing.EventEnvelope;
import com.agricontract.eventing.EventEnvelopeCodec;
import com.agricontract.eventing.correlation.CorrelationIds;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@RequiredArgsConstructor
public class OutboxWriter {

    private final JdbcTemplate jdbc;
    private final EventEnvelopeCodec codec;

    /**
     * A root event (no causationId) written while a request or message is handled takes that correlationId instead of
     * the one passed in, so one id leads from the request to everything it caused (#530, D185). A derived event keeps
     * what its publisher inherited, and so does a scheduled job, which has no request.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void append(EventEnvelope event) {
        EventEnvelope envelope = event.causationId() != null ? event
                : CorrelationIds.current().map(event::withCorrelationId).orElse(event);
        jdbc.update(
                "INSERT INTO event_outbox (event_id, event_type, aggregate_id, envelope) VALUES (?, ?, ?, ?)",
                envelope.eventId().toString(),
                envelope.eventType(),
                envelope.aggregateId(),
                codec.toJson(envelope)
        );
    }
}
