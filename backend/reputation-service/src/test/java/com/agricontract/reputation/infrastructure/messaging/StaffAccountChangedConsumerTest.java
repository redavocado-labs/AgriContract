package com.agricontract.reputation.infrastructure.messaging;

import com.agricontract.eventing.EventEnvelopeCodec;
import com.agricontract.reputation.application.usecase.ManageGovernanceActions;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.dao.DataAccessResourceFailureException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class StaffAccountChangedConsumerTest {
    private final ManageGovernanceActions actions = mock(ManageGovernanceActions.class);
    private final StaffAccountChangedConsumer consumer = new StaffAccountChangedConsumer(new EventEnvelopeCodec(), actions);
    private final UUID event = UUID.randomUUID(), user = UUID.randomUUID();

    @Test void handlesLockAndUnlock() {
        var input = event();
        consumer.accept(ReputationFactConsumerTest.message(input));
        verify(actions).staffAccountChanged(event, user, true);
        ((ObjectNode) input.get("payload")).put("action", "UNLOCKED");
        consumer.accept(ReputationFactConsumerTest.message(input));
        verify(actions).staffAccountChanged(event, user, false);
    }

    @Test void userSubjectMatchesFrozenStaffEventContract() throws Exception {
        com.agricontract.reputation.infrastructure.contract.FrozenSchemas.assertEvent("userStaffAccountChanged", event());
    }

    @Test void invalidEventsGoToDlqAndDatabaseFailuresAreRetried() {
        var input = event();
        ((ObjectNode) input.get("payload")).put("userId", "bad");
        assertThatThrownBy(() -> consumer.accept(ReputationFactConsumerTest.message(input)))
                .isInstanceOf(AmqpRejectAndDontRequeueException.class);
        verifyNoInteractions(actions);
        var failure = new DataAccessResourceFailureException("unavailable");
        doThrow(failure).when(actions).staffAccountChanged(event, user, true);
        assertThatThrownBy(() -> consumer.accept(ReputationFactConsumerTest.message(event()))).isSameAs(failure);
    }

    @Test void subjectIdOtherThanPayloadUserIsRejected() {
        var input = event();
        ((ObjectNode) input.get("subject")).put("id", UUID.randomUUID().toString());
        assertThatThrownBy(() -> consumer.accept(ReputationFactConsumerTest.message(input)))
                .isInstanceOf(AmqpRejectAndDontRequeueException.class);
        verifyNoInteractions(actions);
    }

    @Test void reasonLimitCountsUnicodeCodePoints() {
        var input = event();
        var payload = (ObjectNode) input.get("payload");
        payload.put("reason", "\uD83D\uDE80".repeat(1000));
        consumer.accept(ReputationFactConsumerTest.message(input));
        verify(actions).staffAccountChanged(event, user, true);
        payload.put("reason", "\uD83D\uDE80".repeat(1001));
        assertThatThrownBy(() -> consumer.accept(ReputationFactConsumerTest.message(input)))
                .isInstanceOf(AmqpRejectAndDontRequeueException.class);
        verifyNoMoreInteractions(actions);
    }

    private ObjectNode event() {
        var e = new ObjectMapper().createObjectNode();
        e.put("eventId", event.toString()); e.put("eventType", "user.staff_account_changed");
        e.put("eventVersion", 1); e.put("occurredAt", "2026-12-01T00:00:00Z");
        e.put("producer", "user-service"); e.put("aggregateId", user.toString());
        var subject = e.putObject("subject"); subject.put("type", "USER"); subject.put("id", user.toString());
        var p = e.putObject("payload"); p.put("userId", user.toString()); p.put("role", "OPERATOR");
        p.put("action", "LOCKED"); p.put("actorUserId", UUID.randomUUID().toString());
        p.put("reason", "locked"); p.put("occurredAt", "2026-12-01T00:00:00Z");
        return e;
    }
}
