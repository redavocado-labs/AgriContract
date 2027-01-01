package com.agricontract.user.infrastructure.messaging;

import com.agricontract.eventing.EventEnvelope;
import com.agricontract.eventing.correlation.CorrelationIds;
import com.agricontract.eventing.outbox.OutboxWriter;
import com.agricontract.user.application.port.StaffAccountPublisher;
import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.model.vo.Role;
import com.agricontract.user.domain.model.vo.StaffAccountAction;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * user.staff_account_changed (golden-flow-events.yaml; audit-service, inspection-service and reputation-service
 * consume it) and notification.staff_account_changed_requested to every other ADMIN (notification-commands.yaml),
 * design §13. Both belong to one request: they share its correlationId (a new one outside a request) and the command
 * is caused by the event. The envelope carries no subject: USER is still a planned subject type (event-envelope.yaml),
 * so the subject is payload.userId. LICENCE_SHORTENED has no mail.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class OutboxStaffAccountPublisher implements StaffAccountPublisher {

    static final String PRODUCER = "user-service";
    static final String EVENT_TYPE = "user.staff_account_changed";
    static final String COMMAND_TYPE = "notification.staff_account_changed_requested";

    private final OutboxWriter outbox;

    @Override
    public void staffAccountChanged(UserProfile account, StaffAccountAction action, String actorUserId, String reason,
                                    Instant occurredAt, List<UserProfile> otherAdmins) {
        String userId = account.getUserId().value();
        String correlationId = CorrelationIds.current().orElseGet(() -> UUID.randomUUID().toString());

        Map<String, Object> event = new LinkedHashMap<>();
        event.put("userId", userId);
        event.put("role", account.getRole().name());
        event.put("action", action.name());
        event.put("actorUserId", actorUserId);
        event.put("reason", reason);
        Instant licence = account.getRole() == Role.INSPECTOR ? account.getAuthorizationExpiresAt() : null;
        event.put("authorizationExpiresAt", licence == null ? null : licence.toString());
        event.put("occurredAt", occurredAt.toString());
        UUID eventId = UUID.randomUUID();
        outbox.append(new EventEnvelope(eventId, EVENT_TYPE, 1, occurredAt, PRODUCER, userId, correlationId, null,
                null, event));

        if (action == StaffAccountAction.LICENCE_SHORTENED) {
            return;
        }
        List<Map<String, Object>> recipients = otherAdmins.stream()
                .filter(admin -> admin.verifiedContactEmail() != null)
                .map(admin -> {
                    Map<String, Object> recipient = new LinkedHashMap<>();
                    recipient.put("userId", admin.getUserId().value());
                    recipient.put("email", admin.verifiedContactEmail());
                    recipient.put("role", Role.ADMIN.name());
                    return recipient;
                })
                .toList();
        if (recipients.isEmpty()) {
            // The contract needs at least one recipient; the event still reaches the audit chain.
            log.warn("event=staff_account_mail_skipped userId={} action={} reason=no_other_admin_with_verified_email",
                    userId, action);
            return;
        }
        Map<String, Object> command = new LinkedHashMap<>();
        command.put("userId", userId);
        command.put("role", account.getRole().name());
        command.put("action", action.name());
        command.put("actorUserId", actorUserId);
        command.put("reason", reason);
        command.put("occurredAt", occurredAt.toString());
        command.put("recipients", recipients);
        outbox.append(new EventEnvelope(UUID.randomUUID(), COMMAND_TYPE, 1, occurredAt, PRODUCER, userId,
                correlationId, eventId.toString(), null, command));
    }
}
