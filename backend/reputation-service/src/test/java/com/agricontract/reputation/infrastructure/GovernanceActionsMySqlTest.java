package com.agricontract.reputation.infrastructure;

import com.agricontract.eventing.EventEnvelopeCodec;
import com.agricontract.eventing.outbox.OutboxWriter;
import com.agricontract.reputation.application.usecase.LockEventLifecycle;
import com.agricontract.reputation.application.usecase.ManageGovernanceActions;
import com.agricontract.reputation.application.usecase.ManageGovernanceActions.Actor;
import com.agricontract.reputation.infrastructure.messaging.OutboxLockEventPublisher;
import com.agricontract.reputation.infrastructure.contract.FrozenSchemas;
import com.agricontract.reputation.infrastructure.persistence.JdbcGovernanceActionStore;
import com.agricontract.reputation.infrastructure.persistence.JdbcLockStateStore;
import com.agricontract.reputation.infrastructure.persistence.SpringTransactionRunner;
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
            new OutboxLockEventPublisher(new OutboxWriter(runtime, new EventEnvelopeCodec()))));
    final UUID operator = UUID.randomUUID();
    final UUID arbitrator = UUID.randomUUID();

    @AfterEach void clear() {
        for (String table : List.of("governance_action_request", "lock_event_receipt", "event_outbox",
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

    @Test void approvalIsAtomicAndRetainsOverlappingLock() throws Exception {
        UUID user = UUID.randomUUID();
        UUID shorter = lock(user, 2);
        UUID longer = lock(user, 4);
        UUID id = actions.proposeUnlock(maker(), longer, "reviewed evidence");
        actions.approve(checker(), id);
        assertThat(jdbc.queryForObject("SELECT status FROM governance_action_request WHERE request_id=?", String.class, id.toString())).isEqualTo("APPROVED");
        assertThat(count("lock_override_event")).isEqualTo(1);
        assertThat(count("lock_entry")).isEqualTo(2);
        assertThat(jdbc.queryForObject("SELECT lock_revision FROM user_lock_state WHERE user_id=?", Long.class, user.toString())).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT effective_locked_until FROM user_lock_state WHERE user_id=?", LocalDateTime.class, user.toString()))
                .isEqualTo(jdbc.queryForObject("SELECT locked_until FROM lock_entry WHERE entry_id=?", LocalDateTime.class, shorter.toString()));
        assertThat(count("event_outbox")).isEqualTo(1);
        String envelope = jdbc.queryForObject("SELECT envelope FROM event_outbox", String.class);
        FrozenSchemas.assertEvent("reputationUnlocked", new ObjectMapper().readTree(envelope));
        assertThatThrownBy(() -> actions.approve(checker(), id)).isInstanceOf(IllegalStateException.class);
        assertThat(count("event_outbox")).isEqualTo(1);
    }

    @Test void rejectionIsTerminalAndHasNoBusinessEffect() {
        UUID id = actions.proposeUnlock(maker(), lock(UUID.randomUUID(), 2), "reviewed");
        actions.reject(checker(), id);
        assertThatThrownBy(() -> actions.approve(checker(), id)).isInstanceOf(IllegalStateException.class);
        assertThat(count("lock_override_event")).isZero();
        assertThat(count("event_outbox")).isZero();
    }

    @Test void enforcesRolesIdentityAndReason() {
        UUID entry = lock(UUID.randomUUID(), 2);
        assertThatThrownBy(() -> actions.proposeUnlock(new Actor(operator, List.of("ADMIN")), entry, "x"))
                .isInstanceOf(SecurityException.class);
        assertThatThrownBy(() -> actions.proposeUnlock(new Actor(operator, List.of("OPERATOR", "ARBITRATOR")), entry, "x"))
                .isInstanceOf(SecurityException.class);
        assertThatThrownBy(() -> actions.proposeUnlock(maker(), entry, "   ")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> actions.proposeUnlock(maker(), UUID.randomUUID(), "x")).isInstanceOf(IllegalArgumentException.class);
        UUID id = actions.proposeUnlock(maker(), entry, "x");
        assertThatThrownBy(() -> actions.approve(new Actor(operator, List.of("ARBITRATOR")), id))
                .isInstanceOf(SecurityException.class);
        assertThatThrownBy(() -> actions.reject(maker(), id)).isInstanceOf(SecurityException.class);
        assertThatThrownBy(() -> actions.approve(new Actor(arbitrator, List.of("ADMIN")), id))
                .isInstanceOf(SecurityException.class);
        assertThat(count("lock_override_event")).isZero();
    }

    @Test void concurrentApproveAndRejectHaveOneTerminalDecision() throws Exception {
        UUID id = actions.proposeUnlock(maker(), lock(UUID.randomUUID(), 2), "reviewed");
        var outcomes = ReputationMySqlTest.race(() -> decideSafely(id, true), () -> decideSafely(id, false));
        assertThat(outcomes).containsExactlyInAnyOrder("WON", "CONFLICT");
        String status = jdbc.queryForObject("SELECT status FROM governance_action_request WHERE request_id=?", String.class, id.toString());
        assertThat(status).isIn("APPROVED", "REJECTED");
        assertThat(count("lock_override_event")).isEqualTo("APPROVED".equals(status) ? 1 : 0);
        assertThat(count("event_outbox")).isEqualTo("APPROVED".equals(status) ? 1 : 0);
    }

    String decideSafely(UUID id, boolean approve) {
        try {
            if (approve) actions.approve(checker(), id); else actions.reject(checker(), id);
            return "WON";
        } catch (IllegalStateException conflict) { return "CONFLICT"; }
    }

    @Test void staleTargetRollsBackDecisionAndEffect() {
        UUID user = UUID.randomUUID();
        UUID entry = lock(user, 2);
        UUID id = actions.proposeUnlock(maker(), entry, "reviewed");
        jdbc.update("""
                INSERT INTO lock_override_event (event_id,lock_entry_id,override_type,reason,proposed_by,approved_by)
                VALUES (?,?,'UNLOCK_EARLY','earlier override',?,?)
                """, UUID.randomUUID().toString(), entry.toString(), UUID.randomUUID().toString(), UUID.randomUUID().toString());
        assertThatThrownBy(() -> actions.approve(checker(), id)).isInstanceOf(IllegalStateException.class);
        assertThat(jdbc.queryForObject("SELECT status FROM governance_action_request WHERE request_id=?", String.class, id.toString())).isEqualTo("PROPOSED");
        assertThat(count("lock_override_event")).isEqualTo(1);
        assertThat(count("event_outbox")).isZero();
    }
}
