package com.agricontract.user.infrastructure.messaging;

import com.agricontract.eventing.EventEnvelope;
import com.agricontract.eventing.outbox.OutboxWriter;
import com.agricontract.user.application.port.InspectorLicenceReminderPublisher;
import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.model.vo.LicenceReminderStage;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * notification.inspector_licence_reminder_requested (notification-commands.yaml, design §13). notification-service
 * deduplicates on inspectorUserId + expiresAt + stage + recipient email; user-service writes each one once
 * (inspector_licence_reminder). No event causes it: causationId is null.
 */
@Component
@RequiredArgsConstructor
public class OutboxInspectorLicenceReminderPublisher implements InspectorLicenceReminderPublisher {

    static final String PRODUCER = "user-service";
    static final String COMMAND_TYPE = "notification.inspector_licence_reminder_requested";

    private final OutboxWriter outbox;

    @Override
    public void reminderDue(UserProfile inspector, LicenceReminderStage stage, List<UserProfile> recipients,
                            Instant occurredAt) {
        String inspectorId = inspector.getUserId().value();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("inspectorUserId", inspectorId);
        payload.put("stage", stage.name());
        payload.put("expiresAt", inspector.getAuthorizationExpiresAt().toString());
        payload.put("recipients", recipients.stream().map(recipient -> {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("userId", recipient.getUserId().value());
            entry.put("email", recipient.verifiedContactEmail());
            entry.put("role", recipient.getRole().name());
            return entry;
        }).toList());
        outbox.append(new EventEnvelope(UUID.randomUUID(), COMMAND_TYPE, 1, occurredAt, PRODUCER, inspectorId,
                UUID.randomUUID().toString(), null, null, payload));
    }
}
