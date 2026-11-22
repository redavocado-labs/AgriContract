package com.agricontract.inspection.infrastructure.messaging;

import com.agricontract.eventing.EventEnvelope;
import com.agricontract.eventing.outbox.OutboxWriter;
import com.agricontract.inspection.application.usecase.InitiateLevel2Inspection.Commission;
import com.agricontract.inspection.application.usecase.InitiateLevel2Inspection.Events;
import com.agricontract.inspection.application.usecase.InitiateLevel2Inspection.Recipient;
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
    public void append(Commission c, List<Recipient> recipients, String intakeAddress, String correlationId) {
        var audit = Map.<String,Object>of("contractId", c.contractId(), "commissionId", c.id(),
                "org", c.org(), "requestedAt", c.requestedAt().toString());
        outbox.append(envelope(c, "inspection.level2_commissioned", correlationId, audit));
        var recipientMaps = recipients.stream().map(r -> {
            Map<String,Object> m = new LinkedHashMap<>();
            m.put("userId", r.userId()); m.put("email", r.email()); m.put("role", r.role());
            return m;
        }).toList();
        var notification = Map.<String,Object>of("commissionId", c.id(), "contractId", c.contractId(),
                "recipients", recipientMaps, "org", c.org(), "intakeAddress", intakeAddress);
        outbox.append(envelope(c, "notification.level2_commission_requested", correlationId, notification));
    }
    private EventEnvelope envelope(Commission c, String type, String correlation, Map<String,Object> payload) {
        return new EventEnvelope(UUID.randomUUID(), type, 1, c.requestedAt(), "inspection-service",
                c.id(), correlation, null, null, payload);
    }
}
