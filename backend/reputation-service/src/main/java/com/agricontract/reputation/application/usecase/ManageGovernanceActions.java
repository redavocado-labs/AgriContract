package com.agricontract.reputation.application.usecase;

import com.agricontract.reputation.application.port.GovernanceActionStore;
import com.agricontract.reputation.application.dto.GovernanceViews;
import com.agricontract.reputation.application.port.GovernanceEventPublisher;
import com.agricontract.reputation.application.port.PairRiskState;
import com.agricontract.reputation.application.port.TransactionRunner;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.stereotype.Service;

@Service
public class ManageGovernanceActions {
    public static class Conflict extends RuntimeException { public Conflict(String message) { super(message); } }
    public static class NotFound extends RuntimeException { public NotFound(String message) { super(message); } }
    public static class Unavailable extends RuntimeException { public Unavailable(String message) { super(message); } }
    public record Actor(UUID id, List<String> roles) {
        public Actor { Objects.requireNonNull(id); roles = List.copyOf(roles); }
        public void require(String role) {
            if (roles.size() != 1 || !roles.getFirst().equals(role)) throw new SecurityException("Role separation required");
        }
        public void requireStaff() {
            if (roles.size() != 1 || !(roles.getFirst().equals("OPERATOR") || roles.getFirst().equals("ARBITRATOR")))
                throw new SecurityException("Staff role required");
        }
    }

    private final TransactionRunner transactions;
    private final GovernanceActionStore actions;
    private final LockEventLifecycle locks;
    private final PairRiskState pairs;
    private final GovernanceEventPublisher events;
    private final com.agricontract.reputation.application.port.DeadLetterProposals deadLetters;

    public ManageGovernanceActions(TransactionRunner transactions, GovernanceActionStore actions,
                                   LockEventLifecycle locks, PairRiskState pairs, GovernanceEventPublisher events,
                                   com.agricontract.reputation.application.port.DeadLetterProposals deadLetters) {
        this.transactions = transactions;
        this.actions = actions;
        this.locks = locks;
        this.pairs = pairs;
        this.events = events;
        this.deadLetters = deadLetters;
    }

    public GovernanceViews.Action proposeUnlock(Actor operator, UUID actionId, UUID lockEntryId, String reason) {
        operator.require("OPERATOR");
        Objects.requireNonNull(actionId); Objects.requireNonNull(lockEntryId);
        String clean = required(reason, "Reason");
        return transactions.inTransaction(() -> {
            actions.lockProposer(operator.id());
            var replay = actions.acquire(actionId);
            if (replay != null) {
                if (replay.type().equals("UNLOCK_EARLY") && replay.proposer().equals(operator.id())
                        && replay.lock().entryId().equals(lockEntryId) && replay.reason().equals(clean)) return view(replay);
                throw new Conflict("Idempotency key reused for different action");
            }
            if (actions.lock(lockEntryId) == null) throw new NotFound("Lock not found");
            var target = actions.activeLock(lockEntryId);
            if (target == null) throw new Conflict("Lock is no longer active");
            var action = new GovernanceActionStore.Action(actionId, "UNLOCK_EARLY", target, null,
                    clean, operator.id(), actions.now(), "PROPOSED", null, null, null);
            actions.propose(action);
            events.recorded(action, "PROPOSED", null, null, action.proposedAt());
            return view(action);
        });
    }

    public GovernanceViews.Action proposeClear(Actor operator, UUID actionId, UUID buyerId, UUID sellerId, String reason) {
        operator.require("OPERATOR");
        Objects.requireNonNull(actionId);
        Objects.requireNonNull(buyerId); Objects.requireNonNull(sellerId);
        if (buyerId.equals(sellerId)) throw new IllegalArgumentException("Buyer and seller must differ");
        String clean = required(reason, "Reason");
        return transactions.inTransaction(() -> {
            actions.lockProposer(operator.id());
            var replay = actions.acquire(actionId);
            if (replay != null) {
                if (replay.type().equals("CLEAR_ELEVATED_RISK") && replay.proposer().equals(operator.id())
                        && replay.pair().buyerId().equals(buyerId) && replay.pair().sellerId().equals(sellerId)
                        && replay.reason().equals(clean)) return view(replay);
                throw new Conflict("Idempotency key reused for different action");
            }
            if (pairs.requireElevated(buyerId, sellerId) == null) throw new NotFound("Pair not found");
            var action = new GovernanceActionStore.Action(actionId, "CLEAR_ELEVATED_RISK", null,
                    new GovernanceActionStore.PairTarget(buyerId, sellerId), clean, operator.id(),
                    actions.now(), "PROPOSED", null, null, null);
            actions.propose(action);
            events.recorded(action, "PROPOSED", null, null, action.proposedAt());
            return view(action);
        });
    }

    public void approve(Actor arbitrator, UUID actionId, UUID commandId, String note) { decide(arbitrator, actionId, commandId, note, true); }
    public void reject(Actor arbitrator, UUID actionId, UUID commandId, String note) { decide(arbitrator, actionId, commandId, note, false); }

    public void staffAccountChanged(UUID eventId, UUID userId, boolean locked) {
        Objects.requireNonNull(eventId);
        Objects.requireNonNull(userId);
        transactions.inTransaction(() -> {
            if (!actions.claimStaffEvent(eventId) || !locked) return;
            actions.lockProposer(userId);
            for (var action : actions.pendingByProposer(userId)) {
                var now = actions.now();
                actions.cancel(action.id(), now);
                events.recorded(action, "CANCELLED", null, "PROPOSER_LOCKED", now);
            }
            deadLetters.cancelForLockedStaff(userId, eventId);
        });
    }

    private void decide(Actor arbitrator, UUID actionId, UUID commandId, String note, boolean approve) {
        arbitrator.require("ARBITRATOR");
        Objects.requireNonNull(actionId);
        Objects.requireNonNull(commandId);
        String clean = required(note, "Note");
        transactions.inTransaction(() -> {
            var action = actions.acquire(actionId);
            if (action == null) throw new NotFound("Action not found");
            if (action.proposer().equals(arbitrator.id())) throw new SecurityException("Maker cannot be checker");
            var command = new GovernanceActionStore.Decision(actionId, approve ? "APPROVED" : "REJECTED", arbitrator.id(), clean);
            var replay = actions.decision(commandId);
            if (replay != null) {
                if (replay.equals(command) && action.status().equals(command.status())
                        && arbitrator.id().equals(action.decidedBy()) && clean.equals(action.decisionNote())) return;
                throw new Conflict("Idempotency key reused for different decision");
            }
            if (!"PROPOSED".equals(action.status())) throw new Conflict("Action already decided");
            // The action row lock serializes retries; the unique command key also guards reuse on another action.
            actions.recordDecision(commandId, command);
            if (approve) {
                if ("UNLOCK_EARLY".equals(action.type())) {
                    boolean applied = locks.unlockedEarly(action.lock().userId(), action.id(),
                            action.id().toString(), () -> actions.appendOverride(action, arbitrator.id()));
                    if (!applied) throw new Conflict("Override already applied");
                } else {
                    pairs.clear(action.pair().buyerId(), action.pair().sellerId());
                    events.riskCleared(action, arbitrator.id(), actions.now());
                }
            }
            var now = actions.now();
            actions.decide(action.id(), approve ? "APPROVED" : "REJECTED", arbitrator.id(), clean, now);
            events.recorded(action, approve ? "APPROVED" : "REJECTED", arbitrator.id(), clean, now);
        });
    }

    public GovernanceViews.Page<GovernanceViews.Action> listActions(Actor actor, String status,
                                                                                 boolean mine, int page, int size) {
        actor.requireStaff();
        if (mine) actor.require("OPERATOR");
        if (status != null && !List.of("PROPOSED", "APPROVED", "REJECTED", "CANCELLED").contains(status))
            throw new IllegalArgumentException("Invalid status");
        pageSize(page, size);
        var result = actions.listActions(status, mine ? actor.id() : null, page, size);
        return new GovernanceViews.Page<>(result.content().stream().map(ManageGovernanceActions::view).toList(),
                result.page(), result.size(), result.totalElements());
    }
    public GovernanceViews.Page<GovernanceViews.ActiveLock> listLocks(Actor actor, UUID userId,
                                                                                   int page, int size) {
        actor.requireStaff(); pageSize(page, size);
        var result = actions.listActiveLocks(userId, page, size);
        return new GovernanceViews.Page<>(result.content().stream().map(a -> new GovernanceViews.ActiveLock(
                a.lockEntryId(), a.userId(), a.penalizedRole(), a.lockedAt(), a.lockedUntil(),
                a.remedyDecisionId(), a.pendingActionId())).toList(), result.page(), result.size(), result.totalElements());
    }
    public GovernanceViews.Page<GovernanceViews.Pair> listPairs(Actor actor, int page, int size) {
        actor.requireStaff(); pageSize(page, size);
        var result = pairs.listElevated(page, size);
        return new GovernanceViews.Page<>(result.content().stream().map(a -> new GovernanceViews.Pair(
                a.buyerId(), a.sellerId(), a.firstDetectedAt(), a.lastDetectedAt(), a.reviewDueAt(),
                a.contractCount(), a.pendingActionId())).toList(), result.page(), result.size(), result.totalElements());
    }
    private static GovernanceViews.Action view(GovernanceActionStore.Action a) {
        return new GovernanceViews.Action(a.id(), a.type(), a.lock() == null ? null : a.lock().entryId(),
                a.lock() == null ? null : a.lock().userId(), a.pair() == null ? null : a.pair().buyerId(),
                a.pair() == null ? null : a.pair().sellerId(), a.reason(), a.proposer(), a.proposedAt(),
                a.status(), a.decidedBy(), a.decidedAt(), a.decisionNote());
    }

    private static void pageSize(int page, int size) {
        if (page < 0 || size < 1 || size > 100 || (long) page * size > Integer.MAX_VALUE)
            throw new IllegalArgumentException("Invalid page");
    }
    private static String required(String text, String name) {
        if (text == null || text.isBlank() || text.length() > 1000)
            throw new IllegalArgumentException(name + " required (1..1000)");
        return text.strip();
    }
}
