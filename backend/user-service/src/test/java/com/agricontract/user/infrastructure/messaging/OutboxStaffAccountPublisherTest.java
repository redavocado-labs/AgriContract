package com.agricontract.user.infrastructure.messaging;

import com.agricontract.eventing.EventEnvelope;
import com.agricontract.eventing.EventEnvelopeCodec;
import com.agricontract.eventing.correlation.CorrelationIds;
import com.agricontract.eventing.outbox.OutboxWriter;
import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.model.vo.ContactInfo;
import com.agricontract.user.domain.model.vo.Role;
import com.agricontract.user.domain.model.vo.StaffAccountAction;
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
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

class OutboxStaffAccountPublisherTest {

    private static final Instant NOW = Instant.parse("2026-12-20T03:00:00Z");
    private static final Instant LICENCE = Instant.parse("2027-06-30T16:59:59.999Z");
    private static final String ACTOR = "0e66c774-e2dd-42fb-9d4c-d8e4a2d20250";
    private static final String OTHER_ADMIN = "7a1f3c52-9b4e-4d0a-8e6f-2c5b7d9e1a34";
    private static final String UNVERIFIED_ADMIN = "1b2c3d4e-5f60-4718-9a0b-c1d2e3f40516";
    private static final String TARGET = "64a24041-1596-4474-b972-3b016f1a194d";
    private static final String CORRELATION_ID = "3f0b7c1e-5a52-4f0e-9a53-0c1d2e3f4a5b";
    private static final ObjectMapper JSON = new ObjectMapper();

    private final OutboxWriter outbox = mock(OutboxWriter.class);
    private final OutboxStaffAccountPublisher publisher = new OutboxStaffAccountPublisher(outbox);

    @Test
    void locked_writesTheEventAndTheMailToOtherAdminsWithAProvenEmail() throws Exception {
        publisher.staffAccountChanged(inspector(), StaffAccountAction.LOCKED, ACTOR, "Left the company", NOW,
                List.of(admin(OTHER_ADMIN, true), admin(UNVERIFIED_ADMIN, false)));

        List<EventEnvelope> written = written(2);
        EventEnvelope event = written.get(0);
        EventEnvelope command = written.get(1);
        FrozenSchemas.assertEvent("userStaffAccountChanged", JSON.readTree(new EventEnvelopeCodec().toJson(event)));
        FrozenSchemas.assertNotificationCommand("staffAccountChangedRequested",
                JSON.readTree(new EventEnvelopeCodec().toJson(command)));

        assertThat(event.eventType()).isEqualTo("user.staff_account_changed");
        assertThat(event.aggregateId()).isEqualTo(TARGET);
        assertThat(event.subject()).isNull();
        assertThat(event.payload())
                .containsEntry("userId", TARGET)
                .containsEntry("role", "INSPECTOR")
                .containsEntry("action", "LOCKED")
                .containsEntry("actorUserId", ACTOR)
                .containsEntry("reason", "Left the company")
                .containsEntry("authorizationExpiresAt", LICENCE.toString())
                .containsEntry("occurredAt", NOW.toString());

        assertThat(command.eventType()).isEqualTo("notification.staff_account_changed_requested");
        assertThat(command.correlationId()).isEqualTo(event.correlationId()).isNotNull();
        assertThat(command.causationId()).isEqualTo(event.eventId().toString());
        assertThat(command.payload().get("recipients")).isEqualTo(List.of(Map.of("userId", OTHER_ADMIN,
                "email", "admin-7a1f3c52@example.com", "role", "ADMIN")));
    }

    @Test
    void created_hasNoReason_andANonInspectorHasNoLicence() throws Exception {
        UserProfile operator = UserProfile.createStaff(new UserId(TARGET), "Ban Van hanh", Role.OPERATOR,
                "op@example.test", ACTOR, NOW);

        publisher.staffAccountChanged(operator, StaffAccountAction.CREATED, ACTOR, null, NOW,
                List.of(admin(OTHER_ADMIN, true)));

        List<EventEnvelope> written = written(2);
        FrozenSchemas.assertEvent("userStaffAccountChanged",
                JSON.readTree(new EventEnvelopeCodec().toJson(written.get(0))));
        FrozenSchemas.assertNotificationCommand("staffAccountChangedRequested",
                JSON.readTree(new EventEnvelopeCodec().toJson(written.get(1))));
        assertThat(written.get(0).payload()).containsEntry("reason", null).containsEntry("authorizationExpiresAt", null);
    }

    @Test
    void noOtherAdminWithAProvenEmail_writesOnlyTheEvent() {
        publisher.staffAccountChanged(inspector(), StaffAccountAction.UNLOCKED, ACTOR, "Locked by mistake", NOW,
                List.of(admin(UNVERIFIED_ADMIN, false)));

        assertThat(written(1).get(0).eventType()).isEqualTo("user.staff_account_changed");
    }

    @Test
    void insideARequest_theEventAndItsMailCarryTheCorrelationIdOfTheRequest() {
        try (CorrelationIds.Scope ignored = CorrelationIds.open(CORRELATION_ID)) {
            publisher.staffAccountChanged(inspector(), StaffAccountAction.LOCKED, ACTOR, "Left the company", NOW,
                    List.of(admin(OTHER_ADMIN, true)));
        }

        assertThat(written(2)).extracting(EventEnvelope::correlationId)
                .containsExactly(CORRELATION_ID, CORRELATION_ID);
    }

    private List<EventEnvelope> written(int count) {
        ArgumentCaptor<EventEnvelope> captor = ArgumentCaptor.forClass(EventEnvelope.class);
        verify(outbox, times(count)).append(captor.capture());
        return captor.getAllValues();
    }

    private static UserProfile inspector() {
        return UserProfile.reconstitute(new UserId(TARGET), "Giam dinh", Role.INSPECTOR,
                new ContactInfo("i@example.test", null, null), VerificationStatus.VERIFIED, LICENCE, ACTOR, NOW,
                null, null, "i@example.test", NOW, NOW, NOW);
    }

    private static UserProfile admin(String id, boolean emailProven) {
        String email = "admin-" + id.substring(0, 8) + "@example.com";
        return UserProfile.reconstitute(new UserId(id), "Quan tri", Role.ADMIN, new ContactInfo(email, null, null),
                VerificationStatus.VERIFIED, null, null, null, null, null, emailProven ? email : null,
                emailProven ? NOW : null, null, NOW);
    }
}
