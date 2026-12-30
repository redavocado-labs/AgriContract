package com.agricontract.user.infrastructure.messaging;

import com.agricontract.eventing.EventEnvelope;
import com.agricontract.eventing.outbox.OutboxWriter;
import com.agricontract.user.application.port.ConsentChangePublisher;
import com.agricontract.user.domain.model.ConsentRecord;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** consent.changed (golden-flow-events.yaml, design §12): evidence for the audit hash chain. */
@Component
@RequiredArgsConstructor
public class OutboxConsentChangePublisher implements ConsentChangePublisher {

    public static final String EVENT_TYPE = "consent.changed";

    private final OutboxWriter outbox;

    @Override
    public void changed(ConsentRecord record) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("consentRecordId", record.consentRecordId());
        payload.put("code", record.code().name());
        payload.put("scopeType", record.code().scopeType().name());
        payload.put("scopeId", record.scopeId());
        payload.put("action", record.action().name());
        payload.put("statementVersion", record.statementVersion());
        payload.put("statementHash", record.statementHash());
        payload.put("actorUserId", record.actorUserId());
        payload.put("organizationId", record.organizationId());
        payload.put("recordedAt", record.recordedAt().toString());
        outbox.append(new EventEnvelope(UUID.randomUUID(), EVENT_TYPE, 1, record.recordedAt(), "user-service",
                record.consentRecordId(), UUID.randomUUID().toString(), null, null, payload));
    }
}
