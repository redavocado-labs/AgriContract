package com.agricontract.eventing.deadletter;

import com.agricontract.eventing.EventEnvelope;
import com.agricontract.eventing.inbox.ProcessedEventStore;
import com.agricontract.web.error.ApiException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

/**
 * Dead letters of one service (data-governance design §8b.1, #258). A message is moved from {@code <queue>.dlq} into
 * the dead_letter table first; staff then replay or park it there. Replay sends the same bytes to the same queue, so
 * the consumer's dedupe by eventId still holds. Same rules as node-eventing's DeadLetters.
 */
@Slf4j
@RequiredArgsConstructor
public class DeadLetters {

    private final DeadLetterStore store;
    private final DeadLetterSender sender;
    private final DeadLetterQueues queues;
    private final ProcessedEventStore processedEvents;
    private final TransactionTemplate transactions;

    record Command(String deadLetterId, String actorId, String actorRole, String idempotencyKey, String reason) {
    }

    /** Stores a message of {@code <queue>.dlq}; it may be acked only after this returned. */
    void record(DeadMessage message) {
        DeadLetterStore.Recorded recorded = transactions.execute(status -> {
            DeadLetterStore.Recorded result = store.record(message);
            if (result.failedAgain()) {
                store.apply(DeadLetterAction.FAILED_AGAIN, result.deadLetterId(), message.eventId(), null, null, null,
                        null);
            }
            return result;
        });
        log.warn("event=dead_letter_stored deadLetterId={} queue={} eventId={} failedAgain={}",
                recorded.deadLetterId(), message.queue(), message.eventId(), recorded.failedAgain());
    }

    DeadLetterPage page(DeadLetterStatus status, String queue, int page, int size) {
        return transactions.execute(tx -> store.page(status, queue, page, size));
    }

    /** Dead letters that wait for staff (OPEN, PROPOSED); each service's DlqMonitor warns on them. */
    public long countWaiting() {
        return store.countWaiting();
    }

    /** From OPEN or PARKED: sends the message, or proposes it when its queue needs an ADMIN. */
    DeadLetterView replay(Command command) {
        return act(command, Set.of(DeadLetterAction.REPLAYED, DeadLetterAction.PROPOSED), letter -> {
            requireStatus(letter.view(), DeadLetterStatus.OPEN, DeadLetterStatus.PARKED);
            if (letter.view().eventId() == null) {
                throw conflict("The envelope cannot be read: the message can only be parked");
            }
            if (letter.view().approvalRequired()) {
                return DeadLetterAction.PROPOSED;
            }
            send(letter);
            return DeadLetterAction.REPLAYED;
        });
    }

    /** From PROPOSED, by someone other than the proposer: sends the message, or puts it back to OPEN. */
    DeadLetterView decide(Command command, boolean approve) {
        DeadLetterAction outcome = approve ? DeadLetterAction.APPROVED : DeadLetterAction.REFUSED;
        return act(command, Set.of(outcome), letter -> {
            requireStatus(letter.view(), DeadLetterStatus.PROPOSED);
            if (command.actorId().equals(letter.view().proposedBy())) {
                throw new ApiException(HttpStatus.CONFLICT, "SAME_ACTOR",
                        "The proposer cannot decide on their own proposal");
            }
            if (approve) {
                send(letter);
            }
            return outcome;
        });
    }

    /** From OPEN: the message can no longer be processed; it is kept. */
    DeadLetterView park(Command command) {
        return act(command, Set.of(DeadLetterAction.PARKED), letter -> {
            requireStatus(letter.view(), DeadLetterStatus.OPEN);
            return DeadLetterAction.PARKED;
        });
    }

    /** For the shared listener: claims the event and cancels in one transaction. A repeated event is skipped. */
    void onStaffLocked(String userId, EventEnvelope lock) {
        transactions.executeWithoutResult(status -> {
            if (processedEvents.markProcessed(queues.staffQueue(), lock)) {
                cancelProposalsOf(userId, lock.eventId());
            }
        });
    }

    /**
     * The proposer's account was locked: their pending proposals go back to OPEN. For a service that turned the shared
     * listener off: its own consumer calls this inside the transaction in which it claimed the event.
     *
     * @throws IllegalStateException without an active transaction
     */
    public void cancelProposalsOf(String userId, UUID lockEventId) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("cancelProposalsOf needs the caller's transaction");
        }
        List<String[]> proposals = store.lockProposalsOf(userId.toLowerCase());
        for (String[] proposal : proposals) {
            store.apply(DeadLetterAction.CANCELLED, proposal[0], proposal[1], null, null,
                    "The proposer's account was locked (event " + lockEventId + ")", null);
        }
        if (!proposals.isEmpty()) {
            log.info("event=dead_letter_proposals_cancelled userId={} count={}", userId, proposals.size());
        }
    }

    /**
     * The message is sent before the commit: without a confirm everything rolls back, and if the commit itself fails
     * the letter can be replayed again, which the consumer's dedupe makes harmless.
     */
    private DeadLetterView act(Command command, Set<DeadLetterAction> outcomes,
                               Function<DeadLetterStore.Stored, DeadLetterAction> step) {
        String id = command.deadLetterId();
        return transactions.execute(status -> {
            DeadLetterStore.Stored letter = store.lock(id).orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND,
                    "NOT_FOUND", "Unknown dead letter"));
            var earlier = store.actionByKey(id, command.idempotencyKey());
            if (earlier.isPresent()) {
                if (!outcomes.contains(DeadLetterAction.valueOf(earlier.get().action()))
                        || !command.actorId().equals(earlier.get().actorId())
                        || !command.reason().equals(earlier.get().reason())) {
                    throw conflict("This Idempotency-Key was already used for another request");
                }
                return letter.view();
            }
            DeadLetterAction action = step.apply(letter);
            String eventId = letter.view().eventId();
            store.apply(action, id, eventId, command.actorId(), command.actorRole(), command.reason(),
                    command.idempotencyKey());
            log.info("event=dead_letter_{} deadLetterId={} queue={} eventId={} actorId={} actorRole={}",
                    action.name().toLowerCase(), id, letter.view().queue(), eventId, command.actorId(),
                    command.actorRole());
            return store.lock(id).orElseThrow().view();
        });
    }

    private void send(DeadLetterStore.Stored letter) {
        DeadLetterView view = letter.view();
        try {
            sender.send(view.queue(),
                    StoredProperties.toMessage(letter.body(), letter.properties(), view.originalRoutingKey()));
        } catch (Exception e) {
            if (e instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            log.error("event=dead_letter_not_sent deadLetterId={} queue={} error={}", view.deadLetterId(),
                    view.queue(), e.getClass().getSimpleName());
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "SERVICE_UNAVAILABLE",
                    "RabbitMQ did not confirm the message; nothing changed");
        }
    }

    private static void requireStatus(DeadLetterView letter, DeadLetterStatus... allowed) {
        if (!Arrays.asList(allowed).contains(letter.status())) {
            throw conflict("The dead letter is " + letter.status() + "; this action needs " + Arrays.toString(allowed));
        }
    }

    private static ApiException conflict(String message) {
        return new ApiException(HttpStatus.CONFLICT, "DEAD_LETTER_STATE_CONFLICT", message);
    }
}
