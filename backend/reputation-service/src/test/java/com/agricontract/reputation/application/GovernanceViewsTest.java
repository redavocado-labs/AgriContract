package com.agricontract.reputation.application;

import com.agricontract.reputation.application.dto.GovernanceViews;
import com.agricontract.reputation.application.port.*;
import com.agricontract.reputation.application.usecase.*;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

class GovernanceViewsTest {
    private final GovernanceActionStore store = mock(GovernanceActionStore.class);
    private final PairRiskState pairs = mock(PairRiskState.class);
    private final GovernanceEventPublisher events = mock(GovernanceEventPublisher.class);
    private final ManageGovernanceActions actions = new ManageGovernanceActions(new DirectTransactionRunner(),
            store, mock(LockEventLifecycle.class), pairs, events, (userId, eventId) -> { });
    private final UUID actorId = UUID.randomUUID(), id = UUID.randomUUID(), entry = UUID.randomUUID(),
            user = UUID.randomUUID(), buyer = UUID.randomUUID(), seller = UUID.randomUUID();
    private final Instant now = Instant.parse("2026-12-01T00:00:00Z");
    private final ManageGovernanceActions.Actor actor = new ManageGovernanceActions.Actor(actorId, List.of("OPERATOR"));

    @Test void proposalAndReplayReturnTheSameApplicationView() {
        when(store.lock(entry)).thenReturn(new GovernanceActionStore.LockTarget(entry, user));
        when(store.activeLock(entry)).thenReturn(new GovernanceActionStore.LockTarget(entry, user));
        when(store.now()).thenReturn(now);
        var expected = new GovernanceViews.Action(id, "UNLOCK_EARLY", entry, user, null, null,
                "reason", actorId, now, "PROPOSED", null, null, null);
        assertThat(actions.proposeUnlock(actor, id, entry, " reason ")).isEqualTo(expected);
        var persisted = new GovernanceActionStore.Action(id, "UNLOCK_EARLY", new GovernanceActionStore.LockTarget(entry, user),
                null, "reason", actorId, now, "PROPOSED", null, null, null);
        verify(store).propose(persisted);
        when(store.acquire(id)).thenReturn(persisted);
        assertThat(actions.proposeUnlock(actor, id, entry, "reason")).isEqualTo(expected);
        verify(events, times(1)).recorded(persisted, "PROPOSED", null, null, now);
    }

    @Test void listsMapEveryFieldAndKeepPaginationAndNullTargets() {
        var decision = UUID.randomUUID();
        var item = new GovernanceActionStore.Action(id, "CLEAR_ELEVATED_RISK", null,
                new GovernanceActionStore.PairTarget(buyer, seller), "reason", actorId, now,
                "APPROVED", decision, now.plusSeconds(1), "note");
        when(store.listActions("APPROVED", actorId, 2, 3)).thenReturn(new GovernanceActionStore.Page<>(List.of(item), 2, 3, 7));
        assertThat(actions.listActions(actor, "APPROVED", true, 2, 3)).isEqualTo(new GovernanceViews.Page<>(List.of(
                new GovernanceViews.Action(id, "CLEAR_ELEVATED_RISK", null, null, buyer, seller,
                        "reason", actorId, now, "APPROVED", decision, now.plusSeconds(1), "note")), 2, 3, 7));
        when(store.listActiveLocks(user, 2, 3)).thenReturn(new GovernanceActionStore.Page<>(List.of(
                new GovernanceActionStore.ActiveLock(entry, user, "BUYER", now, now.plusSeconds(30), decision, id)), 2, 3, 7));
        assertThat(actions.listLocks(actor, user, 2, 3)).isEqualTo(new GovernanceViews.Page<>(List.of(
                new GovernanceViews.ActiveLock(entry, user, "BUYER", now, now.plusSeconds(30), decision, id)), 2, 3, 7));
        when(pairs.listElevated(2, 3)).thenReturn(new GovernanceActionStore.Page<>(List.of(
                new PairRiskState.Pair(buyer, seller, now, now.plusSeconds(1), now.plusSeconds(30), 5, null)), 2, 3, 7));
        assertThat(actions.listPairs(actor, 2, 3)).isEqualTo(new GovernanceViews.Page<>(List.of(
                new GovernanceViews.Pair(buyer, seller, now, now.plusSeconds(1), now.plusSeconds(30), 5, null)), 2, 3, 7));
    }
}
