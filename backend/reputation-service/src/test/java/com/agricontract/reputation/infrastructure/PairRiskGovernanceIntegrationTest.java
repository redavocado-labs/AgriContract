package com.agricontract.reputation.infrastructure;

import com.agricontract.reputation.application.port.GovernanceActionStore.Action;
import com.agricontract.reputation.application.port.GovernanceActionStore;
import com.agricontract.reputation.application.port.GovernanceEventPublisher;
import com.agricontract.reputation.application.port.PairRiskState;
import com.agricontract.reputation.application.port.PairRiskStore.Detection;
import com.agricontract.reputation.application.port.PairRiskStore.PairId;
import com.agricontract.reputation.application.port.TransactionRunner;
import com.agricontract.reputation.application.usecase.LockEventLifecycle;
import com.agricontract.reputation.application.usecase.ManageGovernanceActions.Actor;
import com.agricontract.reputation.application.usecase.ManageGovernanceActions.Conflict;
import com.agricontract.reputation.application.usecase.ManageGovernanceActions;
import com.agricontract.reputation.application.usecase.ManagePairRisk;
import com.agricontract.reputation.infrastructure.contract.FrozenSchemas;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "spring.rabbitmq.listener.simple.auto-startup=false",
        "gateway.internal-secret=local-integration-gateway-secret"
})
@AutoConfigureMockMvc
class PairRiskGovernanceIntegrationTest {
    private static final String LIST = "/api/v1/admin/reputation/elevated-risk-pairs";
    private static final String ACTIONS = "/api/v1/admin/reputation/actions";
    private static final Instant DETECTED = Instant.parse("2025-01-01T00:00:00Z");
    private final PairId pair = new PairId(UUID.randomUUID(), UUID.randomUUID());
    private final UUID operator = UUID.randomUUID();
    private final UUID arbitrator = UUID.randomUUID();
    private final UUID action = UUID.randomUUID();

    @DynamicPropertySource static void properties(DynamicPropertyRegistry registry) {
        ReputationDatabaseFixture.properties(registry);
    }

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired ManagePairRisk risk;
    @Autowired JdbcTemplate jdbc;
    @Autowired ManageGovernanceActions governance;
    @Autowired TransactionRunner transactions;
    @Autowired GovernanceActionStore store;
    @Autowired PairRiskState pairState;
    @Autowired LockEventLifecycle locks;
    @Autowired GovernanceEventPublisher publisher;

    @BeforeEach
    @AfterEach
    void clean() {
        var admin = ReputationDatabaseFixture.ADMIN;
        admin.update("DELETE FROM pair_risk_detection_receipt");
        admin.update("DELETE FROM pair_risk_state");
        admin.update("DELETE FROM governance_decision_command");
        admin.update("DELETE FROM governance_action_request");
        admin.update("DELETE FROM event_outbox");
    }

    @RepeatedTest(3)
    void authorizedStaffSeeFrozenProjectionAndMakerCheckerPersistsItsOwnClearance() throws Exception {
        // Reproduce the CI interference without removing or suppressing a valid unrelated expiry event.
        var unrelated = new PairId(UUID.randomUUID(), UUID.randomUUID());
        risk.detect(new Detection(UUID.randomUUID(), unrelated, DETECTED, 5));
        risk.expire(unrelated, Instant.parse("2025-07-01T00:00:00Z"), "unrelated-expiry");
        risk.detect(new Detection(UUID.randomUUID(), pair, DETECTED, 5));
        var first = mvc.perform(auth(get(LIST), operator, "OPERATOR"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content[0].buyerId").value(pair.buyerId().toString()))
                .andExpect(jsonPath("$.content[0].pendingActionId").value(org.hamcrest.Matchers.nullValue()))
                .andReturn();
        FrozenSchemas.assertResponse("ElevatedRiskPairPage", json.readTree(first.getResponse().getContentAsString()));
        for (var role : new String[]{"BUYER","SELLER","ADMIN","INSPECTOR"}) {
            mvc.perform(auth(get(LIST), UUID.randomUUID(), role)).andExpect(status().isForbidden());
        }
        mvc.perform(auth(get(LIST).param("size", "101"), operator, "OPERATOR")).andExpect(status().isBadRequest());

        propose();
        mvc.perform(auth(get(LIST), arbitrator, "ARBITRATOR")).andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].pendingActionId").value(action.toString()));

        mvc.perform(approve()).andExpect(status().isNoContent());
        mvc.perform(approve()).andExpect(status().isConflict());
        mvc.perform(auth(get(LIST), operator, "OPERATOR")).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));

        var events = jdbc.queryForList("""
                SELECT envelope FROM event_outbox WHERE event_type = 'reputation.elevated_risk_cleared'
                AND JSON_UNQUOTE(JSON_EXTRACT(envelope, '$.payload.buyerId')) = ?
                AND JSON_UNQUOTE(JSON_EXTRACT(envelope, '$.payload.sellerId')) = ?
                """, String.class, pair.buyerId().toString(), pair.sellerId().toString());
        assertThat(events).hasSize(1);
        var event = json.readTree(events.getFirst());
        FrozenSchemas.assertEvent("reputationElevatedRiskCleared", event);
        var payload = event.path("payload");
        assertThat(payload.path("clearReason").asText()).isEqualTo("GOVERNANCE_APPROVED");
        assertThat(payload.path("proposedByOperatorId").asText()).isEqualTo(operator.toString());
        assertThat(payload.path("approvedByArbitratorId").asText()).isEqualTo(arbitrator.toString());
        assertThat(payload.path("clearedByArbitratorId").asText()).isEqualTo(arbitrator.toString());
        var expired = json.readTree(jdbc.queryForObject("""
                SELECT envelope FROM event_outbox WHERE event_type = 'reputation.elevated_risk_cleared'
                AND JSON_UNQUOTE(JSON_EXTRACT(envelope, '$.payload.buyerId')) = ?
                AND JSON_UNQUOTE(JSON_EXTRACT(envelope, '$.payload.sellerId')) = ?
                """, String.class, unrelated.buyerId().toString(), unrelated.sellerId().toString()));
        FrozenSchemas.assertEvent("reputationElevatedRiskCleared", expired);
        assertThat(expired.path("payload").path("clearReason").asText()).isEqualTo("EXPIRED_NO_RECURRENCE");
    }

    @Test void expiryWinningBeforeApprovalDoesNotAllowASecondClearance() throws Exception {
        risk.detect(new Detection(UUID.randomUUID(), pair, DETECTED, 5));
        propose();
        risk.expire(pair, Instant.parse("2025-07-01T00:00:00Z"), "expiry-run");
        mvc.perform(approve()).andExpect(status().isConflict());
        assertThat(jdbc.queryForObject("SELECT status FROM governance_action_request WHERE request_id = ?",
                String.class, action.toString())).isEqualTo("PROPOSED");
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM event_outbox WHERE event_type = 'reputation.elevated_risk_cleared'", Integer.class)).isEqualTo(1);
    }


    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings = {"approve", "reject"})
    void httpExactRetriesReturn204AndConflictingCommandsReturn409(String operation) throws Exception {
        risk.detect(new Detection(UUID.randomUUID(), pair, DETECTED, 5));
        propose();
        UUID key = UUID.randomUUID();
        mvc.perform(decision(operation, key, arbitrator, "ARBITRATOR", "  reviewed  ")).andExpect(status().isNoContent());
        var before = jdbc.queryForMap("SELECT * FROM governance_action_request WHERE request_id=?", action.toString());
        mvc.perform(decision(operation, key, arbitrator, "ARBITRATOR", "reviewed")).andExpect(status().isNoContent());
        assertThat(jdbc.queryForMap("SELECT * FROM governance_action_request WHERE request_id=?", action.toString())).isEqualTo(before);
        mvc.perform(decision(operation, key, arbitrator, "ARBITRATOR", "changed")).andExpect(status().isConflict());
        mvc.perform(decision(operation, key, UUID.randomUUID(), "ARBITRATOR", "reviewed")).andExpect(status().isConflict());
        mvc.perform(decision(operation, key, operator, "OPERATOR", "reviewed")).andExpect(status().isForbidden());
        mvc.perform(decision(operation.equals("approve") ? "reject" : "approve", key, arbitrator, "ARBITRATOR", "reviewed"))
                .andExpect(status().isConflict());
        mvc.perform(decision(operation, UUID.randomUUID(), arbitrator, "ARBITRATOR", "reviewed")).andExpect(status().isConflict());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM governance_decision_command", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM event_outbox", Integer.class)).isEqualTo(operation.equals("approve") ? 3 : 2);
        assertThat(jdbc.queryForObject("SELECT status FROM pair_risk_state", String.class))
                .isEqualTo(operation.equals("approve") ? "NORMAL" : "ELEVATED_RISK");
        for (String envelope : jdbc.queryForList("SELECT envelope FROM event_outbox WHERE event_type='reputation.governance_action_recorded'", String.class))
            FrozenSchemas.assertEvent("reputationGovernanceActionRecorded", json.readTree(envelope));
    }

    @Test void failedAuditRollsBackPairDecisionIdentityAndBothOutboxWrites() throws Exception {
        risk.detect(new Detection(UUID.randomUUID(), pair, DETECTED, 5));
        propose();
        var broken = new GovernanceEventPublisher() {
            public void recorded(Action a, String stage,
                                 UUID actor, String note, Instant now) {
                publisher.recorded(a, stage, actor, note, now);
                throw new IllegalStateException("failure after audit insert");
            }
            public void riskCleared(Action a, UUID actor, Instant now) {
                publisher.riskCleared(a, actor, now);
            }
        };
        var failing = new ManageGovernanceActions(transactions, store, locks, pairState, broken);
        UUID key = UUID.randomUUID();
        assertThatThrownBy(() -> failing.approve(checker(), action, key, "yes"))
                .isInstanceOf(IllegalStateException.class);
        assertThat(jdbc.queryForObject("SELECT status FROM pair_risk_state", String.class)).isEqualTo("ELEVATED_RISK");
        assertThat(jdbc.queryForObject("SELECT status FROM governance_action_request", String.class)).isEqualTo("PROPOSED");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM governance_decision_command", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM event_outbox", Integer.class)).isEqualTo(1);
        governance.approve(checker(), action, key, "yes");
        risk.expire(pair, Instant.parse("2025-07-01T00:00:00Z"), "expiry-after-manual");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM event_outbox", Integer.class)).isEqualTo(3);
    }

    @Test void concurrentManualAndExpiryHaveExactlyOneClearance() throws Exception {
        risk.detect(new Detection(UUID.randomUUID(), pair, DETECTED, 5));
        propose();
        var results = ReputationMySqlTest.race(() -> {
            try { governance.approve(checker(), action, UUID.randomUUID(), "yes"); return "APPROVED"; }
            catch (Conflict conflict) { return "CONFLICT"; }
        }, () -> { risk.expire(pair, Instant.parse("2025-07-01T00:00:00Z"), "concurrent-expiry"); return "EXPIRY_DONE"; });
        assertThat(jdbc.queryForObject("SELECT status FROM pair_risk_state", String.class)).isEqualTo("NORMAL");
        var events = jdbc.queryForList("SELECT envelope FROM event_outbox WHERE event_type='reputation.elevated_risk_cleared'", String.class);
        assertThat(events).hasSize(1);
        var event = json.readTree(events.getFirst());
        FrozenSchemas.assertEvent("reputationElevatedRiskCleared", event);
        boolean approved = results.contains("APPROVED");
        assertThat(event.path("payload").path("clearReason").asText()).isEqualTo(approved ? "GOVERNANCE_APPROVED" : "EXPIRED_NO_RECURRENCE");
        assertThat(jdbc.queryForObject("SELECT status FROM governance_action_request", String.class)).isEqualTo(approved ? "APPROVED" : "PROPOSED");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM governance_decision_command", Integer.class)).isEqualTo(approved ? 1 : 0);
    }

    @Test void decisionReceiptsAreAppendOnlyAndEnforceForeignAndUniqueKeys() throws Exception {
        risk.detect(new Detection(UUID.randomUUID(), pair, DETECTED, 5));
        propose();
        UUID key = UUID.randomUUID();
        governance.reject(checker(), action, key, "no");
        for (String sql : List.of("UPDATE governance_decision_command SET note='changed'", "DELETE FROM governance_decision_command",
                "DELETE FROM pair_risk_state", "UPDATE pair_risk_detection_receipt SET detected_at=detected_at")) {
            assertThatThrownBy(() -> jdbc.execute(sql)).isInstanceOf(DataAccessException.class);
        }
        var admin = ReputationDatabaseFixture.ADMIN;
        String insert = "INSERT INTO governance_decision_command VALUES (?,?, 'APPROVED',?,'yes')";
        assertThatThrownBy(() -> admin.update(insert, UUID.randomUUID().toString(), action.toString(), arbitrator.toString()))
                .isInstanceOf(DuplicateKeyException.class);
        assertThatThrownBy(() -> admin.update(insert, UUID.randomUUID().toString(), UUID.randomUUID().toString(), arbitrator.toString()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private Actor checker() {
        return new Actor(arbitrator, List.of("ARBITRATOR"));
    }
    private MockHttpServletRequestBuilder decision(String operation, UUID key, UUID actor, String role, String note) throws Exception {
        return auth(post(ACTIONS + "/" + action + "/" + operation).header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(java.util.Map.of("note", note))), actor, role);
    }


    @Test void unknownPairIs404AndKnownClearedPairIs409ForNewProposals() throws Exception {
        var body = json.writeValueAsString(java.util.Map.of("actionType", "CLEAR_ELEVATED_RISK",
                "buyerId", pair.buyerId(), "sellerId", pair.sellerId(), "reason", "reviewed"));
        mvc.perform(auth(post(ACTIONS + "/propose").header("Idempotency-Key", UUID.randomUUID())
                .contentType(MediaType.APPLICATION_JSON).content(body), operator, "OPERATOR")).andExpect(status().isNotFound());
        risk.detect(new Detection(UUID.randomUUID(), pair, DETECTED, 5));
        risk.expire(pair, Instant.parse("2025-07-01T00:00:00Z"), "expired");
        mvc.perform(auth(post(ACTIONS + "/propose").header("Idempotency-Key", UUID.randomUUID())
                .contentType(MediaType.APPLICATION_JSON).content(body), operator, "OPERATOR")).andExpect(status().isConflict());
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM governance_action_request", Integer.class)).isZero();
    }

    private void propose() throws Exception {
        mvc.perform(auth(post(ACTIONS + "/propose").header("Idempotency-Key", action)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(java.util.Map.of(
                        "actionType", "CLEAR_ELEVATED_RISK", "buyerId", pair.buyerId(),
                        "sellerId", pair.sellerId(), "reason", "Review complete"))), operator, "OPERATOR"))
                .andExpect(status().isCreated());
    }

    private MockHttpServletRequestBuilder approve() {
        return auth(post(ACTIONS + "/" + action + "/approve").header("Idempotency-Key", UUID.randomUUID())
                .contentType(MediaType.APPLICATION_JSON).content("{\"note\":\"Approved after review\"}"),
                arbitrator, "ARBITRATOR");
    }

    private MockHttpServletRequestBuilder auth(MockHttpServletRequestBuilder request, UUID actor, String role) {
        return request.header("X-Gateway-Secret", "local-integration-gateway-secret")
                .header("X-User-Id", actor.toString()).header("X-User-Role", role);
    }
}
