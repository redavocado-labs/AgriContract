package com.agricontract.reputation.infrastructure.web;

import com.agricontract.reputation.application.dto.GovernanceViews;
import com.agricontract.reputation.application.usecase.ManageGovernanceActions;
import com.agricontract.reputation.infrastructure.config.SecurityConfiguration;
import com.agricontract.reputation.infrastructure.contract.FrozenSchemas;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(controllers = GovernanceController.class,
        excludeAutoConfiguration = UserDetailsServiceAutoConfiguration.class,
        properties = "gateway.internal-secret=governance-http-secret")
@Import({SecurityConfiguration.class, GovernanceExceptionHandler.class})
class GovernanceHttpTest {
    static final UUID MAKER = UUID.randomUUID(), CHECKER = UUID.randomUUID(), ENTRY = UUID.randomUUID(), USER = UUID.randomUUID();
    static final String PROPOSE = "/api/v1/admin/reputation/actions/propose";
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @MockBean ManageGovernanceActions actions;

    MockHttpServletRequestBuilder auth(MockHttpServletRequestBuilder request, UUID id, String role) {
        return request.header("X-Gateway-Secret", "governance-http-secret")
                .header("X-User-Id", id.toString()).header("X-User-Role", role);
    }
    GovernanceViews.Action action() {
        return new GovernanceViews.Action(UUID.randomUUID(), "UNLOCK_EARLY",
                ENTRY, USER, null, null, "reviewed", MAKER,
                Instant.parse("2026-11-30T00:00:00Z"), "PROPOSED", null, null, null);
    }

    @Test void proposalAndStaffListsUseFrozenResponses() throws Exception {
        var item = action();
        when(actions.proposeUnlock(any(), any(), eq(ENTRY), eq("reviewed"))).thenReturn(item);
        var proposed = mvc.perform(auth(post(PROPOSE).header("Idempotency-Key", UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(java.util.Map.of("actionType", "UNLOCK_EARLY",
                                "lockEntryId", ENTRY, "reason", "reviewed"))), MAKER, "OPERATOR"))
                .andExpect(status().isCreated()).andReturn();
        FrozenSchemas.assertResponse("ReputationAction", json.readTree(proposed.getResponse().getContentAsString()));

        when(actions.listActions(any(), eq("PROPOSED"), eq(false), eq(0), eq(20)))
                .thenReturn(new GovernanceViews.Page<>(List.of(item), 0, 20, 1));
        var listed = mvc.perform(auth(get("/api/v1/admin/reputation/actions?status=PROPOSED"), CHECKER, "ARBITRATOR"))
                .andExpect(status().isOk()).andReturn();
        FrozenSchemas.assertResponse("ReputationActionPage", json.readTree(listed.getResponse().getContentAsString()));

        when(actions.listLocks(any(), isNull(), eq(0), eq(20)))
                .thenReturn(new GovernanceViews.Page<>(List.of(new GovernanceViews.ActiveLock(
                        ENTRY, USER, "BUYER", Instant.parse("2026-11-30T00:00:00Z"),
                        Instant.parse("2026-12-30T00:00:00Z"), UUID.randomUUID(), item.id())), 0, 20, 1));
        var locks = mvc.perform(auth(get("/api/v1/admin/reputation/locks"), MAKER, "OPERATOR"))
                .andExpect(status().isOk()).andReturn();
        FrozenSchemas.assertResponse("ReputationActiveLockPage", json.readTree(locks.getResponse().getContentAsString()));
    }

    @Test void cancelledActionListMatchesFrozenResponse() throws Exception {
        var item = new GovernanceViews.Action(UUID.randomUUID(), "UNLOCK_EARLY", ENTRY, USER, null, null,
                "reason", MAKER, Instant.parse("2026-11-30T00:00:00Z"), "CANCELLED", null,
                Instant.parse("2026-12-01T00:00:00Z"), "PROPOSER_LOCKED");
        when(actions.listActions(any(), eq("CANCELLED"), eq(false), eq(0), eq(20)))
                .thenReturn(new GovernanceViews.Page<>(List.of(item), 0, 20, 1));
        var response = mvc.perform(auth(get("/api/v1/admin/reputation/actions?status=CANCELLED"), CHECKER, "ARBITRATOR"))
                .andExpect(status().isOk()).andReturn();
        FrozenSchemas.assertResponse("ReputationActionPage", json.readTree(response.getResponse().getContentAsString()));
    }

    @Test void oneOfAndNotesAreStrictAtHttpBoundary() throws Exception {
        String invalid = json.writeValueAsString(java.util.Map.of("actionType", "UNLOCK_EARLY",
                "lockEntryId", ENTRY, "buyerId", UUID.randomUUID(), "reason", "reviewed"));
        var result = mvc.perform(auth(post(PROPOSE).header("Idempotency-Key", UUID.randomUUID())
                .contentType(MediaType.APPLICATION_JSON).content(invalid), MAKER, "OPERATOR"))
                .andExpect(status().isBadRequest()).andReturn();
        FrozenSchemas.assertResponse("ErrorEnvelope", json.readTree(result.getResponse().getContentAsString()));
        mvc.perform(auth(post("/api/v1/admin/reputation/actions/" + UUID.randomUUID() + "/approve")
                .header("Idempotency-Key", UUID.randomUUID()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"note\":\"\"}"), CHECKER, "ARBITRATOR")).andExpect(status().isBadRequest());
        mvc.perform(auth(post("/api/v1/admin/reputation/actions/" + UUID.randomUUID() + "/reject")
                .header("Idempotency-Key", UUID.randomUUID()).contentType(MediaType.APPLICATION_JSON)
                .content("{}"), CHECKER, "ARBITRATOR")).andExpect(status().isBadRequest());
        verifyNoInteractions(actions);
    }

    @Test void serviceRoutesEnforceRolesAndTrustedGatewayIdentity() throws Exception {
        var request = post(PROPOSE).header("Idempotency-Key", UUID.randomUUID())
                .contentType(MediaType.APPLICATION_JSON).content("{}");
        mvc.perform(request).andExpect(status().isUnauthorized());
        mvc.perform(auth(post(PROPOSE).header("Idempotency-Key", UUID.randomUUID())
                .contentType(MediaType.APPLICATION_JSON).content("{}"), MAKER, "ADMIN"))
                .andExpect(status().isForbidden());
        mvc.perform(auth(post("/api/v1/admin/reputation/actions/" + UUID.randomUUID() + "/approve")
                .header("Idempotency-Key", UUID.randomUUID()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"note\":\"yes\"}"), MAKER, "OPERATOR"))
                .andExpect(status().isForbidden());
        mvc.perform(auth(get("/api/v1/admin/reputation/locks"), MAKER, "BUYER"))
                .andExpect(status().isForbidden());
    }

    @Test void pairListRejectsBuyerAndSeller() throws Exception {
        for (String role : List.of("BUYER", "SELLER"))
            mvc.perform(auth(get("/api/v1/admin/reputation/elevated-risk-pairs"), MAKER, role))
                    .andExpect(status().isForbidden());
        verifyNoInteractions(actions);
    }

    @Test void validPairTargetReachesGovernanceAndReturnsFrozenAction() throws Exception {
        UUID buyer = UUID.randomUUID(), seller = UUID.randomUUID(), id = UUID.randomUUID();
        var result = new GovernanceViews.Action(id, "CLEAR_ELEVATED_RISK", null, null, buyer, seller, "reviewed", MAKER,
                Instant.parse("2026-11-30T00:00:00Z"), "PROPOSED", null, null, null);
        when(actions.proposeClear(any(), eq(id), eq(buyer), eq(seller), eq("reviewed"))).thenReturn(result);
        var response = mvc.perform(auth(post(PROPOSE).header("Idempotency-Key", id)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(java.util.Map.of("actionType", "CLEAR_ELEVATED_RISK",
                        "buyerId", buyer, "sellerId", seller, "reason", "reviewed"))), MAKER, "OPERATOR"))
                .andExpect(status().isCreated()).andReturn();
        FrozenSchemas.assertResponse("ReputationAction", json.readTree(response.getResponse().getContentAsString()));
    }

    @Test void decisionsReturn204AndConflictMapsTo409() throws Exception {
        UUID id = UUID.randomUUID();
        UUID key = UUID.randomUUID();
        String route = "/api/v1/admin/reputation/actions/" + id;
        mvc.perform(auth(post(route + "/approve").header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON).content("{\"note\":\"reviewed\"}"),
                CHECKER, "ARBITRATOR")).andExpect(status().isNoContent());
        verify(actions).approve(any(), eq(id), eq(key), eq("reviewed"));
        doThrow(new ManageGovernanceActions.Conflict("already proposed"))
                .when(actions).reject(any(), eq(id), any(), eq("rejected"));
        var conflict = mvc.perform(auth(post(route + "/reject").header("Idempotency-Key", UUID.randomUUID())
                .contentType(MediaType.APPLICATION_JSON).content("{\"note\":\"rejected\"}"),
                CHECKER, "ARBITRATOR")).andExpect(status().isConflict()).andReturn();
        FrozenSchemas.assertResponse("ErrorEnvelope", json.readTree(conflict.getResponse().getContentAsString()));
    }

    @Test void pairListResponseMatchesFrozenSchemaWhenAuthoritativeAdapterIsPresent() throws Exception {
        var pair = new GovernanceViews.Pair(
                UUID.randomUUID(), UUID.randomUUID(), Instant.parse("2026-01-01T00:00:00Z"),
                Instant.parse("2026-11-01T00:00:00Z"), Instant.parse("2027-05-01T00:00:00Z"), 5, null);
        when(actions.listPairs(any(), eq(0), eq(20)))
                .thenReturn(new GovernanceViews.Page<>(List.of(pair), 0, 20, 1));
        var result = mvc.perform(auth(get("/api/v1/admin/reputation/elevated-risk-pairs"), CHECKER, "ARBITRATOR"))
                .andExpect(status().isOk()).andReturn();
        FrozenSchemas.assertResponse("ElevatedRiskPairPage", json.readTree(result.getResponse().getContentAsString()));
    }
}
