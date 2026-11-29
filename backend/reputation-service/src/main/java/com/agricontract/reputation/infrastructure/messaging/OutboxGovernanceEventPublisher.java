package com.agricontract.reputation.infrastructure.messaging;

import com.agricontract.eventing.EventEnvelope;
import com.agricontract.eventing.outbox.OutboxWriter;
import com.agricontract.reputation.application.port.GovernanceActionStore;
import com.agricontract.reputation.application.port.GovernanceEventPublisher;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class OutboxGovernanceEventPublisher implements GovernanceEventPublisher {
    private final OutboxWriter outbox;
    public OutboxGovernanceEventPublisher(OutboxWriter outbox) { this.outbox = outbox; }

    @Override public void recorded(GovernanceActionStore.Action action, String stage, UUID arbitrator,
                                   String note, Instant occurredAt) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("actionId", action.id().toString());
        payload.put("actionType", action.type());
        payload.put("stage", stage);
        payload.put("lockEntryId", string(action.lock() == null ? null : action.lock().entryId()));
        payload.put("targetUserId", string(action.lock() == null ? null : action.lock().userId()));
        payload.put("buyerId", string(action.pair() == null ? null : action.pair().buyerId()));
        payload.put("sellerId", string(action.pair() == null ? null : action.pair().sellerId()));
        payload.put("operatorId", action.proposer().toString());
        payload.put("arbitratorId", string(arbitrator));
        payload.put("reason", action.reason());
        payload.put("note", note);
        payload.put("occurredAt", occurredAt.toString());
        append("reputation.governance_action_recorded", action, occurredAt, payload);
    }

    @Override public void riskCleared(GovernanceActionStore.Action action, UUID arbitrator, Instant occurredAt) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("buyerId", action.pair().buyerId().toString());
        payload.put("sellerId", action.pair().sellerId().toString());
        payload.put("clearReason", "GOVERNANCE_APPROVED");
        payload.put("clearedByArbitratorId", arbitrator.toString());
        payload.put("reason", action.reason());
        payload.put("proposedByOperatorId", action.proposer().toString());
        payload.put("approvedByArbitratorId", arbitrator.toString());
        append("reputation.elevated_risk_cleared", action, occurredAt, payload);
    }

    private void append(String type, GovernanceActionStore.Action action, Instant when, Map<String, Object> payload) {
        outbox.append(new EventEnvelope(UUID.randomUUID(), type, 1, when, "reputation-service",
                action.id().toString(), action.id().toString(), null, null, payload));
    }
    private static String string(UUID id) { return id == null ? null : id.toString(); }
}
