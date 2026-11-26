package com.agricontract.reputation.application.usecase;

import com.agricontract.reputation.application.port.GovernanceActionStore;
import com.agricontract.reputation.application.port.TransactionRunner;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** Internal workflow. The frozen HTTP proposal cannot identify a lock entry; no route calls this yet. */
@Service
public class ManageGovernanceActions {
    public record Actor(UUID id, List<String> roles) {
        public Actor { Objects.requireNonNull(id); roles = List.copyOf(roles); }
        public void require(String role) {
            if (roles.size() != 1 || !roles.getFirst().equals(role)) {
                throw new SecurityException("Role separation required");
            }
        }
    }

    private final TransactionRunner transactions;
    private final GovernanceActionStore actions;
    private final LockEventLifecycle locks;

    public ManageGovernanceActions(TransactionRunner transactions, GovernanceActionStore actions,
                                   LockEventLifecycle locks) {
        this.transactions = transactions;
        this.actions = actions;
        this.locks = locks;
    }

    public UUID proposeUnlock(Actor operator, UUID lockEntryId, String reason) {
        operator.require("OPERATOR");
        Objects.requireNonNull(lockEntryId);
        if (reason == null || reason.isBlank()) throw new IllegalArgumentException("Reason required");
        return transactions.inTransaction(() -> {
            var target = actions.activeLock(lockEntryId);
            if (target == null) throw new IllegalArgumentException("Active lock entry required");
            UUID id = UUID.randomUUID();
            actions.propose(new GovernanceActionStore.Action(id, "UNLOCK_EARLY", target,
                    reason.strip(), operator.id(), "PROPOSED"));
            return id;
        });
    }

    public void approve(Actor arbitrator, UUID actionId) {
        decide(arbitrator, actionId, true);
    }

    public void reject(Actor arbitrator, UUID actionId) {
        decide(arbitrator, actionId, false);
    }

    private void decide(Actor arbitrator, UUID actionId, boolean approve) {
        arbitrator.require("ARBITRATOR");
        Objects.requireNonNull(actionId);
        transactions.inTransaction(() -> {
            var action = actions.acquire(actionId);
            if (action == null) throw new IllegalArgumentException("Action not found");
            if (!"PROPOSED".equals(action.status())) throw new IllegalStateException("Action already decided");
            if (action.proposer().equals(arbitrator.id())) throw new SecurityException("Maker cannot be checker");
            if (approve) {
                if (!"UNLOCK_EARLY".equals(action.type()) || action.target() == null) {
                    throw new IllegalStateException("Action target unavailable");
                }
                boolean applied = locks.unlockedEarly(action.target().userId(), action.id(),
                        action.id().toString(), () -> actions.appendOverride(action, arbitrator.id()));
                if (!applied) throw new IllegalStateException("Override already applied");
            }
            actions.decide(action.id(), approve ? "APPROVED" : "REJECTED", arbitrator.id(), actions.now());
        });
    }
}
