package com.agricontract.eventing.deadletter;

import com.agricontract.eventing.EventEnvelope;
import com.agricontract.eventing.EventEnvelopeCodec;
import com.agricontract.eventing.InvalidEnvelopeException;
import lombok.RequiredArgsConstructor;
import org.springframework.amqp.AmqpRejectAndDontRequeueException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.rabbit.annotation.RabbitListener;

import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * user.staff_account_changed (golden-flow-events.yaml userStaffAccountChanged): a locked staff member loses their
 * pending replay proposals (§5.4, D141). Runs on the service's own rabbitListenerContainerFactory, retry included.
 */
@RequiredArgsConstructor
public class StaffAccountLockListener {

    private static final Set<String> ACTIONS = Set.of("CREATED", "LOCKED", "UNLOCKED", "LICENCE_SHORTENED");
    private static final Pattern UUID =
            Pattern.compile("^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$");

    private final EventEnvelopeCodec codec;
    private final DeadLetters deadLetters;

    @RabbitListener(queues = "#{@deadLetterQueues.staffQueue()}")
    public void onStaffAccountChanged(Message message) {
        EventEnvelope event;
        try {
            event = codec.parse(message.getBody());
        } catch (InvalidEnvelopeException | IllegalArgumentException e) {
            throw new AmqpRejectAndDontRequeueException("Malformed event envelope");
        }
        Map<String, Object> payload = event.payload();
        if (!DeadLetterQueues.STAFF_ACCOUNT_CHANGED.equals(event.eventType())
                || !"user-service".equals(event.producer()) || event.eventVersion() != 1 || payload == null
                || !(payload.get("userId") instanceof String userId) || !UUID.matcher(userId).matches()
                || !(payload.get("action") instanceof String action) || !ACTIONS.contains(action)) {
            throw new AmqpRejectAndDontRequeueException("Not a user.staff_account_changed event");
        }
        if ("LOCKED".equals(action)) {
            deadLetters.cancelProposalsOf(userId.toLowerCase(), event);
        }
    }
}
