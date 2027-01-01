package com.agricontract.user.infrastructure.messaging;

import com.agricontract.eventing.EventEnvelope;
import com.agricontract.eventing.outbox.OutboxWriter;
import com.agricontract.user.application.dto.AccountRecoveryNotice;
import com.agricontract.user.application.port.AccountRecoveryNoticePublisher;
import com.agricontract.user.domain.model.vo.AccountRecoveryStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

// notification.account_recovery_notice_requested (notification-commands.yaml, design §14), aggregate = the account, and
// notification.account_recovery_result_requested, aggregate = the request since the command names no account.
@Component
@RequiredArgsConstructor
public class OutboxAccountRecoveryNoticePublisher implements AccountRecoveryNoticePublisher {

    static final String PRODUCER = "user-service";
    static final String COMMAND_TYPE = "notification.account_recovery_notice_requested";

    static final String RESULT_TYPE = "notification.account_recovery_result_requested";

    private final OutboxWriter outbox;

    @Override
    public void publish(AccountRecoveryNotice notice) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("userId", notice.userId());
        payload.put("requestId", notice.requestId());
        payload.put("stage", notice.stage().name());
        payload.put("waitUntil", notice.waitUntil() == null ? null : notice.waitUntil().toString());
        payload.put("objectionLinkToken", notice.objectionLinkToken());
        payload.put("recipients", notice.recipients().stream().map(r -> {
            Map<String, Object> recipient = new LinkedHashMap<>();
            recipient.put("userId", r.userId());
            recipient.put("email", r.email());
            recipient.put("role", r.role());
            return recipient;
        }).toList());
        outbox.append(new EventEnvelope(UUID.randomUUID(), COMMAND_TYPE, 1, notice.occurredAt(), PRODUCER,
                notice.userId(), UUID.randomUUID().toString(), null, null, payload));
    }

    @Override
    public void publishResult(String requestId, String recipientEmail, AccountRecoveryStatus result,
                              Instant occurredAt) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("requestId", requestId);
        payload.put("recipientEmail", recipientEmail);
        payload.put("result", result.name());
        outbox.append(new EventEnvelope(UUID.randomUUID(), RESULT_TYPE, 1, occurredAt, PRODUCER, requestId,
                UUID.randomUUID().toString(), null, null, payload));
    }
}
