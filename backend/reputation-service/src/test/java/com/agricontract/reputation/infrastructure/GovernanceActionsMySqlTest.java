package com.agricontract.reputation.infrastructure;

import com.agricontract.eventing.EventEnvelopeCodec;
import com.agricontract.eventing.outbox.OutboxWriter;
import com.agricontract.reputation.application.usecase.LockEventLifecycle;
import com.agricontract.reputation.application.usecase.ManageGovernanceActions;
import com.agricontract.reputation.application.usecase.ManageGovernanceActions.Actor;
import com.agricontract.reputation.application.port.GovernanceActionStore;
import com.agricontract.reputation.application.port.GovernanceEventPublisher;
import com.agricontract.reputation.infrastructure.messaging.OutboxLockEventPublisher;
import com.agricontract.reputation.infrastructure.messaging.OutboxGovernanceEventPublisher;
import com.agricontract.reputation.infrastructure.contract.FrozenSchemas;
import com.agricontract.reputation.infrastructure.persistence.JdbcGovernanceActionStore;
import com.agricontract.reputation.infrastructure.persistence.JdbcLockStateStore;
import com.agricontract.reputation.infrastructure.persistence.SpringTransactionRunner;
import com.agricontract.reputation.infrastructure.persistence.GovernancePairRiskAdapter;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import static org.assertj.core.api.Assertions.*;

class GovernanceActionsMySqlTest {
    final JdbcTemplate jdbc = ReputationDatabaseFixture.ADMIN;
    final JdbcTemplate runtime = new JdbcTemplate(new DriverManagerDataSource(
            ReputationDatabaseFixture.MYSQL.getJdbcUrl(), "reputation_runtime", "test-only-runtime-password"));
    final SpringTransactionRunner transactions = new SpringTransactionRunner(new DataSourceTransactionManager(runtime.getDataSource()));
    final ManageGovernanceActions actions = new ManageGovernanceActions(transactions,
            new JdbcGovernanceActionStore(runtime), new LockEventLifecycle(transactions, new JdbcLockStateStore(runtime),
            new OutboxLockEventPublisher(new OutboxWriter(runtime, new EventEnvelopeCodec()))),
            new GovernancePairRiskAdapter(new com.agricontract.reputation.infrastructure.persistence.JdbcPairRiskStore(runtime), transactions, new org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate(runtime)),
            new OutboxGovernanceEventPublisher(new OutboxWriter(runtime, new EventEnvelopeCodec())), (ignoredUser, ignoredEvent) -> { });
    final UUID operator = UUID.randomUUID();
    final UUID arbitrator = UUID.randomUUID();

    @AfterEach void clear() {
        for (String table : List.of("governance_staff_event_receipt", "governance_proposer_mutex", "governance_decision_command", "governance_action_request", "pair_risk_state", "lock_event_receipt", "event_outbox",
                "user_lock_state", "lock_override_event", "lock_entry")) jdbc.update("DELETE FROM " + table);
    }

    Actor maker() { return new Actor(operator, List.of("OPERATOR")); }
    Actor checker() { return new Actor(arbitrator, List.of("ARBITRATOR")); }
    UUID lock(UUID user, int days) {
        UUID entry = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO lock_entry (entry_id,source_event_id,remedy_decision_id,contract_id,user_id,penalized_role,
                repeat_offense_multiplier,track_record_multiplier,zero_progress_multiplier,lock_duration_days,locked_until,decided_at)
                VALUES (?,?,?,?,?,'BUYER',1,1,1,30,?,UTC_TIMESTAMP(6))
                """, entry.toString(), UUID.randomUUID().toString(), UUID.randomUUID().toString(),
                UUID.randomUUID().toString(), user.toString(), LocalDateTime.now(java.time.Clock.systemUTC()).plusDays(days));
        return entry;
    }
    int count(String table) { return jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class); }
    UUID proposeUnlock(Actor actor, UUID entry, String reason) {
        return actions.proposeUnlock(actor, UUID.randomUUID(), entry, reason).id();
    }

    @Test void staffLockCancelsPendingOncePreservesReasonAndAllowsReplacement() throws Exception {
        UUID entry = lock(UUID.randomUUID(), 2);
        UUID id = proposeUnlock(maker(), entry, "original reason");
        UUID eventId = UUID.randomUUID();
        actions.staffAccountChanged(eventId, operator, true);
        actions.staffAccountChanged(eventId, operator, true);
        var row = jdbc.queryForMap("SELECT status,reason,decided_by,decided_role,decided_at,decision_note FROM governance_action_request WHERE request_id=?", id.toString());
        assertThat(row).containsEntry("status", "CANCELLED").containsEntry("reason", "original reason")
                .containsEntry("decided_by", null).containsEntry("decided_role", null).containsEntry("decision_note", "PROPOSER_LOCKED");
        assertThat(row.get("decided_at")).isNotNull();
        assertThatThrownBy(() -> actions.approve(checker(), id, UUID.randomUUID(), "approve")).isInstanceOf(ManageGovernanceActions.Conflict.class);
        assertThatThrownBy(() -> actions.reject(checker(), id, UUID.randomUUID(), "reject")).isInstanceOf(ManageGovernanceActions.Conflict.class);
        var envelope = new ObjectMapper().readTree(jdbc.queryForObject("SELECT envelope FROM event_outbox ORDER BY id DESC LIMIT 1", String.class));
        assertThat(envelope.path("payload").path("stage").asText()).isEqualTo("CANCELLED");
        assertThat(envelope.path("payload").path("reason").asText()).isEqualTo("original reason");
        assertThat(envelope.path("payload").path("note").asText()).isEqualTo("PROPOSER_LOCKED");
        assertThat(envelope.path("payload").path("arbitratorId").isNull()).isTrue();
        assertThat(count("event_outbox")).isEqualTo(2);
        actions.staffAccountChanged(UUID.randomUUID(), operator, false);
        assertThat(actions.listActions(maker(), "CANCELLED", true, 0, 10).content()).hasSize(1);
        proposeUnlock(new Actor(UUID.randomUUID(), List.of("OPERATOR")), entry, "replacement");
        assertThat(count("event_outbox")).isEqualTo(3);
    }

    @Test void cancellationAndDecisionSerializeOnActionRow() throws Exception {
        UUID id = proposeUnlock(maker(), lock(UUID.randomUUID(), 2), "reason");
        var results = ReputationMySqlTest.race(() -> { actions.staffAccountChanged(UUID.randomUUID(), operator, true); return "LOCK"; },
                () -> decideSafely(id, false));
        assertThat(results).contains("LOCK");
        String status = jdbc.queryForObject("SELECT status FROM governance_action_request WHERE request_id=?", String.class, id.toString());
        assertThat(status).isIn("CANCELLED", "REJECTED");
        assertThat(count("event_outbox")).isEqualTo(2);
    }

    @Test void lockCancelsBothProposalTypesAndLeavesOtherMakersAndDecisionsUntouched() {
        UUID buyer = UUID.randomUUID(), seller = UUID.randomUUID();
        jdbc.update("INSERT INTO pair_risk_state VALUES (?,?,'ELEVATED_RISK',UTC_TIMESTAMP(6),UTC_TIMESTAMP(6),DATE_ADD(UTC_TIMESTAMP(6), INTERVAL 1 DAY),1)", buyer.toString(), seller.toString());
        UUID clear = actions.proposeClear(maker(), UUID.randomUUID(), buyer, seller, "clear reason").id();
        UUID unlock = proposeUnlock(maker(), lock(UUID.randomUUID(), 2), "unlock reason");
        UUID other = proposeUnlock(new Actor(UUID.randomUUID(), List.of("OPERATOR")), lock(UUID.randomUUID(), 2), "other");
        UUID decided = proposeUnlock(maker(), lock(UUID.randomUUID(), 2), "decided");
        actions.reject(checker(), decided, UUID.randomUUID(), "rejected");
        actions.staffAccountChanged(UUID.randomUUID(), operator, true);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM governance_action_request WHERE request_id IN (?,?) AND status='CANCELLED'", Integer.class, clear.toString(), unlock.toString())).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT status FROM governance_action_request WHERE request_id=?", String.class, other.toString())).isEqualTo("PROPOSED");
        assertThat(jdbc.queryForObject("SELECT status FROM governance_action_request WHERE request_id=?", String.class, decided.toString())).isEqualTo("REJECTED");
        assertThat(jdbc.queryForObject("SELECT status FROM pair_risk_state WHERE buyer_id=? AND seller_id=?", String.class, buyer.toString(), seller.toString())).isEqualTo("ELEVATED_RISK");
        assertThat(count("event_outbox")).isEqualTo(7);
    }

    @Test void failedOutboxRollsBackCancellationAndReceiptSoDeliveryCanRetry() {
        UUID id = proposeUnlock(maker(), lock(UUID.randomUUID(), 2), "reason");
        UUID eventId = UUID.randomUUID();
        var publisher = org.mockito.Mockito.mock(GovernanceEventPublisher.class);
        org.mockito.Mockito.doThrow(new IllegalStateException("outbox unavailable")).when(publisher)
                .recorded(org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.eq("CANCELLED"),
                        org.mockito.ArgumentMatchers.isNull(), org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.any());
        var failing = new ManageGovernanceActions(transactions, new JdbcGovernanceActionStore(runtime), null, null, publisher, (ignoredUser, ignoredEvent) -> { });
        assertThatThrownBy(() -> failing.staffAccountChanged(eventId, operator, true)).isInstanceOf(IllegalStateException.class);
        assertThat(jdbc.queryForObject("SELECT status FROM governance_action_request WHERE request_id=?", String.class, id.toString())).isEqualTo("PROPOSED");
        assertThat(count("governance_staff_event_receipt")).isZero();
        actions.staffAccountChanged(eventId, operator, true);
        assertThat(jdbc.queryForObject("SELECT status FROM governance_action_request WHERE request_id=?", String.class, id.toString())).isEqualTo("CANCELLED");
    }

    @Test void cancellationEventMatchesGovernanceContract() throws Exception {
        proposeUnlock(maker(), lock(UUID.randomUUID(), 2), "reason");
        actions.staffAccountChanged(UUID.randomUUID(), operator, true);
        var envelope = new ObjectMapper().readTree(jdbc.queryForObject("SELECT envelope FROM event_outbox ORDER BY id DESC LIMIT 1", String.class));
        FrozenSchemas.assertEvent("reputationGovernanceActionRecorded", envelope);
    }

    @Test void approvalIsAtomicAndRetainsOverlappingLock() throws Exception {
        UUID user = UUID.randomUUID();
        UUID shorter = lock(user, 2);
        UUID longer = lock(user, 4);
        UUID id = proposeUnlock(maker(), longer, "reviewed evidence");
        actions.approve(checker(), id, UUID.randomUUID(), "approved after review");
        assertThat(jdbc.queryForObject("SELECT status FROM governance_action_request WHERE request_id=?", String.class, id.toString())).isEqualTo("APPROVED");
        assertThat(count("lock_override_event")).isEqualTo(1);
        assertThat(count("lock_entry")).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT lock_revision FROM user_lock_state WHERE user_id=?", Long.class, user.toString())).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT effective_locked_until FROM user_lock_state WHERE user_id=?", LocalDateTime.class, user.toString()))
                .isEqualTo(jdbc.queryForObject("SELECT locked_until FROM lock_entry WHERE entry_id=?", LocalDateTime.class, shorter.toString()));
        assertThat(count("event_outbox")).isEqualTo(3);
        var envelopes = jdbc.queryForList("SELECT envelope FROM event_outbox ORDER BY id", String.class);
        FrozenSchemas.assertEvent("reputationGovernanceActionRecorded", new ObjectMapper().readTree(envelopes.get(0)));
        FrozenSchemas.assertEvent("reputationUnlocked", new ObjectMapper().readTree(envelopes.get(1)));
        FrozenSchemas.assertEvent("reputationGovernanceActionRecorded", new ObjectMapper().readTree(envelopes.get(2)));
        assertThatThrownBy(() -> actions.approve(checker(), id, UUID.randomUUID(), "again")).isInstanceOf(ManageGovernanceActions.Conflict.class);
        assertThat(count("event_outbox")).isEqualTo(3);
    }

    @Test void rejectionIsTerminalAndHasNoBusinessEffect() {
        UUID id = proposeUnlock(maker(), lock(UUID.randomUUID(), 2), "reviewed");
        actions.reject(checker(), id, UUID.randomUUID(), "insufficient evidence");
        assertThatThrownBy(() -> actions.approve(checker(), id, UUID.randomUUID(), "again")).isInstanceOf(ManageGovernanceActions.Conflict.class);
        assertThat(count("lock_override_event")).isZero();
        assertThat(count("event_outbox")).isEqualTo(2);
    }

    @Test void enforcesRolesIdentityAndReason() {
        UUID entry = lock(UUID.randomUUID(), 2);
        assertThatThrownBy(() -> proposeUnlock(new Actor(operator, List.of("ADMIN")), entry, "x"))
                .isInstanceOf(SecurityException.class);
        assertThatThrownBy(() -> proposeUnlock(new Actor(operator, List.of("OPERATOR", "ARBITRATOR")), entry, "x"))
                .isInstanceOf(SecurityException.class);
        assertThatThrownBy(() -> proposeUnlock(maker(), entry, "   ")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> proposeUnlock(maker(), UUID.randomUUID(), "x")).isInstanceOf(ManageGovernanceActions.NotFound.class);
        UUID id = proposeUnlock(maker(), entry, "x");
        assertThatThrownBy(() -> actions.approve(new Actor(operator, List.of("ARBITRATOR")), id, UUID.randomUUID(), "x"))
                .isInstanceOf(SecurityException.class);
        assertThatThrownBy(() -> actions.reject(maker(), id, UUID.randomUUID(), "x")).isInstanceOf(SecurityException.class);
        assertThatThrownBy(() -> actions.approve(new Actor(arbitrator, List.of("ADMIN")), id, UUID.randomUUID(), "x"))
                .isInstanceOf(SecurityException.class);
        assertThat(count("lock_override_event")).isZero();
    }

    @Test void concurrentApproveAndRejectHaveOneTerminalDecision() throws Exception {
        UUID id = proposeUnlock(maker(), lock(UUID.randomUUID(), 2), "reviewed");
        var outcomes = ReputationMySqlTest.race(() -> decideSafely(id, true), () -> decideSafely(id, false));
        assertThat(outcomes).containsExactlyInAnyOrder("WON", "CONFLICT");
        String status = jdbc.queryForObject("SELECT status FROM governance_action_request WHERE request_id=?", String.class, id.toString());
        assertThat(status).isIn("APPROVED", "REJECTED");
        assertThat(count("lock_override_event")).isEqualTo("APPROVED".equals(status) ? 1 : 0);
        assertThat(count("event_outbox")).isEqualTo("APPROVED".equals(status) ? 3 : 2);
    }

    String decideSafely(UUID id, boolean approve) {
        try {
            if (approve) actions.approve(checker(), id, UUID.randomUUID(), "approved"); else actions.reject(checker(), id, UUID.randomUUID(), "rejected");
            return "WON";
        } catch (ManageGovernanceActions.Conflict conflict) { return "CONFLICT"; }
    }

    @Test void staleTargetRollsBackDecisionAndEffect() {
        UUID user = UUID.randomUUID();
        UUID entry = lock(user, 2);
        UUID id = proposeUnlock(maker(), entry, "reviewed");
        jdbc.update("""
                INSERT INTO lock_override_event (event_id,lock_entry_id,override_type,reason,proposed_by,approved_by)
                VALUES (?,?,'UNLOCK_EARLY','earlier override',?,?)
                """, UUID.randomUUID().toString(), entry.toString(), UUID.randomUUID().toString(), UUID.randomUUID().toString());
        assertThatThrownBy(() -> actions.approve(checker(), id, UUID.randomUUID(), "approved")).isInstanceOf(ManageGovernanceActions.Conflict.class);
        assertThat(jdbc.queryForObject("SELECT status FROM governance_action_request WHERE request_id=?", String.class, id.toString())).isEqualTo("PROPOSED");
        assertThat(count("lock_override_event")).isEqualTo(1);
        assertThat(count("event_outbox")).isEqualTo(1);
    }

    @Test void proposalRetryReusesActionWhileAnotherKeyConflicts() throws Exception {
        UUID entry = lock(UUID.randomUUID(), 2);
        UUID key = UUID.randomUUID();
        var first = actions.proposeUnlock(maker(), key, entry, "reviewed");
        var retry = actions.proposeUnlock(maker(), key, entry, "reviewed");
        assertThat(retry.id()).isEqualTo(first.id());
        assertThat(count("governance_action_request")).isEqualTo(1);
        assertThat(count("event_outbox")).isEqualTo(1);
        assertThatThrownBy(() -> actions.proposeUnlock(maker(), UUID.randomUUID(), entry, "reviewed"))
                .isInstanceOf(ManageGovernanceActions.Conflict.class);
        assertThat(count("event_outbox")).isEqualTo(1);
        FrozenSchemas.assertEvent("reputationGovernanceActionRecorded",
                new ObjectMapper().readTree(jdbc.queryForObject("SELECT envelope FROM event_outbox", String.class)));
    }

    @Test void missingPairCannotCreateAFalseClear() {
        assertThatThrownBy(() -> actions.proposeClear(maker(), UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID(), "reviewed"))
                .isInstanceOf(ManageGovernanceActions.NotFound.class);
        assertThat(count("governance_action_request")).isZero();
        assertThat(count("event_outbox")).isZero();
    }

    @Test void governanceAndClearPublishersMatchFrozenSchemas() throws Exception {
        var eventing = new OutboxGovernanceEventPublisher(new OutboxWriter(runtime, new EventEnvelopeCodec()));
        var action = new com.agricontract.reputation.application.port.GovernanceActionStore.Action(
                UUID.randomUUID(), "CLEAR_ELEVATED_RISK", null,
                new com.agricontract.reputation.application.port.GovernanceActionStore.PairTarget(
                        UUID.randomUUID(), UUID.randomUUID()), "reviewed", operator,
                java.time.Instant.now(), "PROPOSED", null, null, null);
        transactions.inTransaction(() -> {
            eventing.recorded(action, "PROPOSED", null, null, java.time.Instant.now());
            eventing.riskCleared(action, arbitrator, java.time.Instant.now());
        });
        var events = jdbc.queryForList("SELECT envelope FROM event_outbox ORDER BY id", String.class);
        FrozenSchemas.assertEvent("reputationGovernanceActionRecorded", new ObjectMapper().readTree(events.get(0)));
        FrozenSchemas.assertEvent("reputationElevatedRiskCleared", new ObjectMapper().readTree(events.get(1)));
    }

    @Test void failedDecisionAuditRollsBackOverrideProjectionAndUnlockOutbox() {
        UUID user = UUID.randomUUID();
        UUID id = proposeUnlock(maker(), lock(user, 2), "reviewed");
        GovernanceEventPublisher broken = new GovernanceEventPublisher() {
            @Override public void recorded(GovernanceActionStore.Action action, String stage, UUID checker,
                                           String note, java.time.Instant occurredAt) {
                throw new IllegalStateException("audit outbox unavailable");
            }
            @Override public void riskCleared(GovernanceActionStore.Action action, UUID checker,
                                              java.time.Instant occurredAt) { throw new AssertionError(); }
        };
        var failing = new ManageGovernanceActions(transactions, new JdbcGovernanceActionStore(runtime),
                new LockEventLifecycle(transactions, new JdbcLockStateStore(runtime),
                        new OutboxLockEventPublisher(new OutboxWriter(runtime, new EventEnvelopeCodec()))),
                new GovernancePairRiskAdapter(new com.agricontract.reputation.infrastructure.persistence.JdbcPairRiskStore(runtime), transactions, new org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate(runtime)), broken, (ignoredUser, ignoredEvent) -> { });
        assertThatThrownBy(() -> failing.approve(checker(), id, UUID.randomUUID(), "approved"))
                .isInstanceOf(IllegalStateException.class);
        assertThat(jdbc.queryForObject("SELECT status FROM governance_action_request WHERE request_id=?",
                String.class, id.toString())).isEqualTo("PROPOSED");
        assertThat(count("lock_override_event")).isZero();
        assertThat(count("user_lock_state")).isZero();
        assertThat(count("governance_decision_command")).isZero();
        assertThat(count("event_outbox")).isEqualTo(1);
    }

    @Test void staffListsShowOnlyRequestedActionsAndActiveLocks() {
        UUID user = UUID.randomUUID();
        UUID active = lock(user, 2);
        UUID expired = lock(user, -2);
        UUID id = proposeUnlock(maker(), active, "reviewed");
        var own = actions.listActions(maker(), "PROPOSED", true, 0, 20);
        assertThat(own.totalElements()).isEqualTo(1);
        assertThat(own.content()).singleElement().satisfies(a -> assertThat(a.id()).isEqualTo(id));
        var queue = actions.listActions(checker(), "PROPOSED", false, 0, 20);
        assertThat(queue.totalElements()).isEqualTo(1);
        var locks = actions.listLocks(checker(), user, 0, 20);
        assertThat(locks.totalElements()).isEqualTo(1);
        assertThat(locks.content()).singleElement().satisfies(l -> {
            assertThat(l.lockEntryId()).isEqualTo(active);
            assertThat(l.pendingActionId()).isEqualTo(id);
        });
        assertThat(locks.content().stream().map(l -> l.lockEntryId())).doesNotContain(expired);
    }
    ManageGovernanceActions reconstructed() {
        return new ManageGovernanceActions(transactions, new JdbcGovernanceActionStore(runtime),
                new LockEventLifecycle(transactions, new JdbcLockStateStore(runtime),
                        new OutboxLockEventPublisher(new OutboxWriter(runtime, new EventEnvelopeCodec()))),
                new GovernancePairRiskAdapter(new com.agricontract.reputation.infrastructure.persistence.JdbcPairRiskStore(runtime),
                        transactions, new org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate(runtime)),
                new OutboxGovernanceEventPublisher(new OutboxWriter(runtime, new EventEnvelopeCodec())), (ignoredUser, ignoredEvent) -> { });
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
    void exactDecisionRetrySurvivesReconstructionWithoutEffects(boolean approve) {
        UUID user = UUID.randomUUID(), key = UUID.randomUUID();
        UUID id = proposeUnlock(maker(), lock(user, 2), "reviewed");
        if (approve) actions.approve(checker(), id, key, "  reviewed  ");
        else actions.reject(checker(), id, key, "  reviewed  ");
        var snapshot = jdbc.queryForMap("SELECT * FROM governance_action_request WHERE request_id=?", id.toString());
        var restarted = reconstructed();
        if (approve) restarted.approve(checker(), id, key, "reviewed");
        else restarted.reject(checker(), id, key, "reviewed");
        assertThat(jdbc.queryForMap("SELECT * FROM governance_action_request WHERE request_id=?", id.toString())).isEqualTo(snapshot);
        assertThat(count("governance_decision_command")).isEqualTo(1);
        assertThat(count("event_outbox")).isEqualTo(approve ? 3 : 2);
        assertThat(count("lock_override_event")).isEqualTo(approve ? 1 : 0);
        if (approve) assertThat(jdbc.queryForObject("SELECT lock_revision FROM user_lock_state WHERE user_id=?", Long.class, user.toString())).isEqualTo(1);
        assertThatThrownBy(() -> restarted.approve(checker(), id, key, "changed"))
                .isInstanceOf(ManageGovernanceActions.Conflict.class);
        assertThatThrownBy(() -> restarted.reject(checker(), id, key, "changed"))
                .isInstanceOf(ManageGovernanceActions.Conflict.class);
        assertThatThrownBy(() -> restarted.approve(new Actor(UUID.randomUUID(), List.of("ARBITRATOR")), id, key, "reviewed"))
                .isInstanceOf(ManageGovernanceActions.Conflict.class);
        assertThatThrownBy(() -> restarted.approve(maker(), id, key, "reviewed")).isInstanceOf(SecurityException.class);
        if (approve) assertThatThrownBy(() -> restarted.reject(checker(), id, key, "reviewed")).isInstanceOf(ManageGovernanceActions.Conflict.class);
        else assertThatThrownBy(() -> restarted.approve(checker(), id, key, "reviewed")).isInstanceOf(ManageGovernanceActions.Conflict.class);
        assertThat(count("event_outbox")).isEqualTo(approve ? 3 : 2);
    }

    @Test void concurrentExactRetriesCommitOneDecision() throws Exception {
        UUID id = proposeUnlock(maker(), lock(UUID.randomUUID(), 2), "reviewed"), key = UUID.randomUUID();
        var result = ReputationMySqlTest.race(
                () -> { actions.approve(checker(), id, key, "yes"); return "OK"; },
                () -> { reconstructed().approve(checker(), id, key, "yes"); return "OK"; });
        assertThat(result).containsExactly("OK", "OK");
        assertThat(count("governance_decision_command")).isEqualTo(1);
        assertThat(count("event_outbox")).isEqualTo(3);
        assertThat(count("lock_override_event")).isEqualTo(1);
    }

    @Test void commandKeyCannotBeReusedOnAnotherActionEvenConcurrently() throws Exception {
        UUID a = proposeUnlock(maker(), lock(UUID.randomUUID(), 2), "a");
        UUID b = proposeUnlock(maker(), lock(UUID.randomUUID(), 2), "b"), key = UUID.randomUUID();
        var outcomes = ReputationMySqlTest.race(() -> approveWithKey(a, key), () -> approveWithKey(b, key));
        assertThat(outcomes).containsExactlyInAnyOrder("OK", "CONFLICT");
        assertThat(count("governance_decision_command")).isEqualTo(1);
        assertThat(count("lock_override_event")).isEqualTo(1);
        assertThat(count("event_outbox")).isEqualTo(4);
    }
    String approveWithKey(UUID id, UUID key) {
        try { actions.approve(checker(), id, key, "yes"); return "OK"; }
        catch (ManageGovernanceActions.Conflict conflict) { return "CONFLICT"; }
    }

}
