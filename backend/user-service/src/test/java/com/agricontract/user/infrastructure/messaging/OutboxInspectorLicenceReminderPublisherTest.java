package com.agricontract.user.infrastructure.messaging;

import com.agricontract.eventing.EventEnvelope;
import com.agricontract.eventing.EventEnvelopeCodec;
import com.agricontract.eventing.outbox.OutboxWriter;
import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.model.vo.ContactInfo;
import com.agricontract.user.domain.model.vo.LicenceReminderStage;
import com.agricontract.user.domain.model.vo.Role;
import com.agricontract.user.domain.model.vo.UserId;
import com.agricontract.user.domain.model.vo.VerificationStatus;
import com.agricontract.user.infrastructure.contract.FrozenSchemas;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class OutboxInspectorLicenceReminderPublisherTest {

    private static final Instant NOW = Instant.parse("2026-12-22T03:00:00Z");
    private static final Instant EXPIRES = Instant.parse("2026-12-28T16:59:59.999Z");
    private static final String INSPECTOR = "64a24041-1596-4474-b972-3b016f1a194d";
    private static final String OPERATOR = "33eeb16a-f9e0-43ad-97fb-b350b1dfa942";
    private static final ObjectMapper JSON = new ObjectMapper();

    private final OutboxWriter outbox = mock(OutboxWriter.class);
    private final OutboxInspectorLicenceReminderPublisher publisher = new OutboxInspectorLicenceReminderPublisher(outbox);

    @Test
    void writesTheCommandOfTheFrozenContract() throws Exception {
        UserProfile inspector = staff(INSPECTOR, Role.INSPECTOR, EXPIRES);

        publisher.reminderDue(inspector, LicenceReminderStage.DAYS_7,
                List.of(inspector, staff(OPERATOR, Role.OPERATOR, null)), NOW);

        ArgumentCaptor<EventEnvelope> written = ArgumentCaptor.forClass(EventEnvelope.class);
        verify(outbox).append(written.capture());
        EventEnvelope command = written.getValue();
        FrozenSchemas.assertNotificationCommand("inspectorLicenceReminderRequested",
                JSON.readTree(new EventEnvelopeCodec().toJson(command)));
        assertThat(command.eventType()).isEqualTo("notification.inspector_licence_reminder_requested");
        assertThat(command.aggregateId()).isEqualTo(INSPECTOR);
        assertThat(command.causationId()).isNull();
        assertThat(command.payload())
                .containsEntry("inspectorUserId", INSPECTOR)
                .containsEntry("stage", "DAYS_7")
                .containsEntry("expiresAt", EXPIRES.toString())
                .containsEntry("recipients", List.of(
                        Map.of("userId", INSPECTOR, "email", "inspector-64a24041@example.com", "role", "INSPECTOR"),
                        Map.of("userId", OPERATOR, "email", "operator-33eeb16a@example.com", "role", "OPERATOR")));
    }

    private static UserProfile staff(String id, Role role, Instant expiresAt) {
        String email = role.name().toLowerCase(java.util.Locale.ROOT) + "-" + id.substring(0, 8) + "@example.com";
        return UserProfile.reconstitute(new UserId(id), "Nhan vien", role, new ContactInfo(email, null, null),
                VerificationStatus.VERIFIED, expiresAt, OPERATOR, NOW, null, null, email, NOW, null, NOW, NOW);
    }
}
