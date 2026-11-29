package com.agricontract.inspection.infrastructure.messaging;

import com.agricontract.eventing.EventEnvelope;
import com.agricontract.eventing.outbox.OutboxWriter;
import com.agricontract.inspection.application.usecase.InitiateLevel2Inspection.*;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

public class Level2CommissionOutbox implements Events {
    private final OutboxWriter outbox;
    public Level2CommissionOutbox(OutboxWriter outbox) { this.outbox = outbox; }
    @Override @Transactional(propagation = Propagation.MANDATORY)
    public void append(Commission c, List<Recipient> recipients, String intakeAddress) {
        var r = c.request();
        var audit = Map.<String,Object>of("contractId", r.contractId(), "commissionId", c.id(),
                "org", r.org(), "requestedAt", r.requestedAt().toString());
        outbox.append(envelope(c, "inspection.level2_commissioned", audit));
        var recipientMaps = recipients.stream().map(recipient -> {
            Map<String,Object> m = new LinkedHashMap<>();
            m.put("userId", recipient.userId()); m.put("email", recipient.email()); m.put("role", recipient.role());
            return m;
        }).toList();
        var notification = Map.<String,Object>of("commissionId", c.id(), "contractId", r.contractId(),
                "milestoneId", r.milestoneId(), "recipients", recipientMaps, "org", r.org(), "intakeAddress", intakeAddress,
                "requestedAt", r.requestedAt().toString(), "reportDueAt", c.reportDueAt().toString(),
                "contractContext", Map.of("commodity", "COFFEE", "issueType", r.issueType(), "contestedByRole", r.contestedByRole()));
        outbox.append(envelope(c, "notification.level2_commission_requested", notification));
    }
    private EventEnvelope envelope(Commission c, String type, Map<String,Object> payload) {
        var r = c.request();
        return new EventEnvelope(UUID.randomUUID(), type, 1, r.requestedAt(), "inspection-service",
                c.id(), r.correlationId(), r.eventId(), null, payload);
    }
}
