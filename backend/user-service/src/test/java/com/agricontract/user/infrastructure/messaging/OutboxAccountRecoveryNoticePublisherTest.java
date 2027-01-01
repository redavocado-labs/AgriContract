package com.agricontract.user.infrastructure.messaging;

import com.agricontract.eventing.EventEnvelope;
import com.agricontract.eventing.EventEnvelopeCodec;
import com.agricontract.eventing.outbox.OutboxWriter;
import com.agricontract.user.application.dto.AccountRecoveryNotice;
import com.agricontract.user.domain.model.vo.AccountRecoveryStage;
import com.agricontract.user.domain.model.vo.AccountRecoveryStatus;
import com.agricontract.user.infrastructure.contract.FrozenSchemas;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

// The recovery notice against the frozen command schema (design §14).
class OutboxAccountRecoveryNoticePublisherTest {

    private static final Instant NOW = Instant.parse("2026-12-30T03:00:00Z");
    private static final String USER = "64a24041-1596-4474-b972-3b016f1a194d";
    private static final String REQUEST = "7a1f3c52-9b4e-4d0a-8e6f-2c5b7d9e1a34";

    private final OutboxWriter outbox = mock(OutboxWriter.class);
    private final OutboxAccountRecoveryNoticePublisher publisher = new OutboxAccountRecoveryNoticePublisher(outbox);

    @Test
    void requested_carriesTheTokenAndTheEndOfTheWait() throws Exception {
        String token = "a".repeat(43);

        EventEnvelope written = publish(new AccountRecoveryNotice(USER, REQUEST, AccountRecoveryStage.REQUESTED,
                Instant.parse("2027-01-04T16:59:59.999Z"), token, recipients(), NOW));

        assertThat(written.eventType()).isEqualTo("notification.account_recovery_notice_requested");
        assertThat(written.aggregateId()).isEqualTo(USER);
        assertThat(written.payload()).containsEntry("objectionLinkToken", token)
                .containsEntry("waitUntil", "2027-01-04T16:59:59.999Z");
    }

    @Test
    void recoveredByPhone_hasNoRequestNoWaitAndNoToken() throws Exception {
        EventEnvelope written = publish(new AccountRecoveryNotice(USER, null, AccountRecoveryStage.RECOVERED_BY_PHONE,
                null, null, recipients(), NOW));

        assertThat(written.payload()).containsEntry("requestId", null).containsEntry("waitUntil", null)
                .containsEntry("objectionLinkToken", null);
    }

    @Test
    void result_goesToTheNewEmail_andNamesNoAccount() throws Exception {
        publisher.publishResult(REQUEST, "new@example.com", AccountRecoveryStatus.REJECTED, NOW);

        ArgumentCaptor<EventEnvelope> captor = ArgumentCaptor.forClass(EventEnvelope.class);
        verify(outbox).append(captor.capture());
        FrozenSchemas.assertNotificationCommand("accountRecoveryResultRequested",
                new ObjectMapper().readTree(new EventEnvelopeCodec().toJson(captor.getValue())));
        assertThat(captor.getValue().aggregateId()).isEqualTo(REQUEST);
        assertThat(captor.getValue().payload()).containsOnlyKeys("requestId", "recipientEmail", "result");
    }

    private EventEnvelope publish(AccountRecoveryNotice notice) throws Exception {
        publisher.publish(notice);
        ArgumentCaptor<EventEnvelope> captor = ArgumentCaptor.forClass(EventEnvelope.class);
        verify(outbox).append(captor.capture());
        FrozenSchemas.assertNotificationCommand("accountRecoveryNoticeRequested",
                new ObjectMapper().readTree(new EventEnvelopeCodec().toJson(captor.getValue())));
        return captor.getValue();
    }

    private static List<AccountRecoveryNotice.Recipient> recipients() {
        return List.of(new AccountRecoveryNotice.Recipient(USER, "old@example.com", "SELLER"));
    }
}
