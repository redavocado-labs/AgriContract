package com.agricontract.reputation.infrastructure.messaging;

import com.agricontract.eventing.EventEnvelope;
import com.agricontract.eventing.EventSubject;
import com.agricontract.eventing.SubjectType;
import com.agricontract.eventing.outbox.OutboxWriter;
import com.agricontract.reputation.application.port.PairRiskExpiryPublisher;
import com.agricontract.reputation.application.port.PairRiskStore.PairId;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class OutboxPairRiskExpiryPublisher implements PairRiskExpiryPublisher {
    private final OutboxWriter outbox;

    public OutboxPairRiskExpiryPublisher(OutboxWriter outbox) {
        this.outbox = outbox;
    }

    @Override
    public void publish(PairId pair, Instant clearedAt, String correlationId) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("buyerId", pair.buyerId().toString());
        payload.put("sellerId", pair.sellerId().toString());
        payload.put("clearReason", "EXPIRED_NO_RECURRENCE");
        payload.put("reason", "Elevated risk review period elapsed without recurrence");
        payload.put("clearedByArbitratorId", null);
        payload.put("proposedByOperatorId", null);
        payload.put("approvedByArbitratorId", null);
        String pairId = pair.buyerId() + ":" + pair.sellerId();
        outbox.append(new EventEnvelope(UUID.randomUUID(), "reputation.elevated_risk_cleared", 1,
                clearedAt, "reputation-service", pairId, correlationId, null,
                new EventSubject(SubjectType.USER_PAIR, pairId), payload));
    }
}
