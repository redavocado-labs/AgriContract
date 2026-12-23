package com.agricontract.escrow.infrastructure.web;

import com.agricontract.escrow.application.dto.StatementLedgerEntry;
import com.agricontract.escrow.application.exception.BankLedgerUnavailableException;
import com.agricontract.escrow.application.port.BankLedgerReader;
import com.agricontract.escrow.application.usecase.GetContractEscrowUseCase;
import com.agricontract.escrow.application.usecase.GetEscrowSummaryUseCase;
import com.agricontract.escrow.application.usecase.ListFailedMoneyLegsUseCase;
import com.agricontract.escrow.application.usecase.ListParticipantStatementUseCase;
import com.agricontract.escrow.domain.model.EscrowContract;
import com.agricontract.escrow.domain.model.EscrowPosition;
import com.agricontract.escrow.domain.model.EscrowPosition.FundType;
import com.agricontract.escrow.domain.model.EscrowPosition.LockState;
import com.agricontract.escrow.domain.model.EscrowPosition.Payout;
import com.agricontract.escrow.domain.model.FailedMoneyLeg;
import com.agricontract.escrow.domain.repository.EscrowContractRepository;
import com.agricontract.escrow.domain.repository.EscrowPositionRepository;
import com.agricontract.escrow.infrastructure.config.ClockConfig;
import com.agricontract.escrow.infrastructure.config.SecurityConfig;
import com.agricontract.escrow.infrastructure.contract.FrozenSchemas;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(EscrowReadController.class)
@Import({SecurityConfig.class, ClockConfig.class, GetEscrowSummaryUseCase.class, ListParticipantStatementUseCase.class,
        GetContractEscrowUseCase.class, ListFailedMoneyLegsUseCase.class})
@TestPropertySource(properties = "gateway.internal-secret=gateway-secret")
class EscrowReadControllerTest {

    private static final String BUYER = "00000000-0000-0000-0000-000000000001";
    private static final String SELLER = "00000000-0000-0000-0000-000000000002";
    private static final String CONTRACT = "00000000-0000-0000-0000-000000000003";
    private static final String MILESTONE = "00000000-0000-0000-0000-000000000004";
    private static final String ESCROWS = "/api/v1/escrows";
    private static final Instant LOCKED_AT = Instant.parse("2026-12-01T03:00:00Z");

    @Autowired
    private MockMvc mvc;
    @Autowired
    private ObjectMapper mapper;
    @MockBean
    private BankLedgerReader ledger;
    @MockBean
    private EscrowContractRepository contracts;
    @MockBean
    private EscrowPositionRepository positions;

    @BeforeEach
    void oneContract() {
        when(contracts.find(CONTRACT)).thenReturn(Optional.of(new EscrowContract(CONTRACT, BUYER, SELLER, LOCKED_AT)));
        when(contracts.findIdsBySeller(SELLER)).thenReturn(List.of(CONTRACT));
        List<EscrowPosition> all = List.of(
                new EscrowPosition(CONTRACT, FundType.BUYER_DEPOSIT, null, null, BUYER, new BigDecimal("50"),
                        LockState.FAILED, null, "account closed", List.of()),
                new EscrowPosition(CONTRACT, FundType.MILESTONE_PAYMENT, MILESTONE, 1, BUYER, new BigDecimal("100"),
                        LockState.HELD, LOCKED_AT, null,
                        List.of(new Payout(SELLER, new BigDecimal("100"), null, "bank said no"))));
        when(positions.findByContract(CONTRACT)).thenReturn(all);
        when(positions.findByParticipant(any())).thenReturn(all);
    }

    @Test
    void theSummaryMatchesTheContract() throws Exception {
        JsonNode body = ok("/summary", "SELLER", SELLER);

        FrozenSchemas.assertApiSchema("EscrowSummary", body);
        assertThat(body.at("/nextPayouts/0/amount").asText()).isEqualTo("100.00");
        assertThat(body.at("/nextPayouts/0/expectedAt").isNull()).isTrue();
    }

    @Test
    void entriesArePagedNewestFirst_andFiltered() throws Exception {
        String other = "00000000-0000-0000-0000-000000000009";
        when(ledger.entriesOfParticipant(eq(UUID.fromString(BUYER)), any(), any())).thenReturn(List.of(
                entry("2026-12-01T00:00:00Z", CONTRACT, "LOCK_BUYER_DEPOSIT", "50"),
                entry("2026-12-02T00:00:00Z", CONTRACT, "LOCK_MILESTONE_PAYMENT", "100"),
                entry("2026-12-03T00:00:00Z", other, "REFUND_TO_BUYER", "7.5")));

        JsonNode first = ok("/entries?size=2", "BUYER", BUYER);
        for (JsonNode row : first.path("content")) {
            FrozenSchemas.assertApiSchema("EscrowEntry", row);
        }
        assertThat(first.path("content").findValuesAsText("amount")).containsExactly("7.50", "100.00");
        assertThat(first.path("totalElements").asInt()).isEqualTo(3);
        assertThat(first.path("totalPages").asInt()).isEqualTo(2);
        assertThat(ok("/entries?size=2&page=1", "BUYER", BUYER).path("content").findValuesAsText("amount"))
                .containsExactly("50.00");
        assertThat(ok("/entries?page=10000&size=100", "BUYER", BUYER).path("content")).isEmpty();
        assertThat(ok("/entries?direction=IN", "BUYER", BUYER).path("totalElements").asInt()).isEqualTo(1);
        assertThat(ok("/entries?contractId=" + CONTRACT, "BUYER", BUYER).path("totalElements").asInt()).isEqualTo(2);
    }

    @Test
    void onlyTheOperatorIsToldWhyMoneyDoesNotMove() throws Exception {
        JsonNode party = ok("/contracts/" + CONTRACT, "BUYER", BUYER);
        FrozenSchemas.assertApiSchema("ContractEscrow", party);
        assertThat(party.toString()).doesNotContain("failureReason");
        assertThat(party.at("/totals/locked").asText()).isEqualTo("100.00");
        assertThat(party.at("/deposits/0/status").asText()).isEqualTo("LOCK_FAILED");

        JsonNode operator = ok("/contracts/" + CONTRACT, "OPERATOR", UUID.randomUUID().toString());
        FrozenSchemas.assertApiSchema("ContractEscrow", operator);
        assertThat(operator.at("/deposits/0/failureReason").asText()).isEqualTo("account closed");
        assertThat(operator.at("/milestones/0/failureReason").asText()).isEqualTo("bank said no");
    }

    @Test
    void aStrangerIsRefused_andAnUnknownContractIsNotFound() throws Exception {
        mvc.perform(as("/contracts/" + CONTRACT, "BUYER", UUID.randomUUID().toString()))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("FORBIDDEN"));
        mvc.perform(as("/contracts/" + UUID.randomUUID(), "OPERATOR", BUYER))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("CONTRACT_ESCROW_NOT_FOUND"));
    }

    @Test
    void failedLegsMatchTheContract() throws Exception {
        when(positions.findFailed(FailedMoneyLeg.Kind.SETTLEMENT_LEG, 20, 20)).thenReturn(List.of(new FailedMoneyLeg(
                FailedMoneyLeg.Kind.SETTLEMENT_LEG, CONTRACT, MILESTONE, new BigDecimal("100"), "bank said no", 3, null)));
        when(positions.countFailed(FailedMoneyLeg.Kind.SETTLEMENT_LEG)).thenReturn(21L);

        JsonNode body = ok("/failed-legs?kind=SETTLEMENT_LEG&page=1", "OPERATOR", BUYER);

        FrozenSchemas.assertApiSchema("FailedMoneyLegPage", body);
        assertThat(body.path("totalPages").asInt()).isEqualTo(2);
    }

    @ParameterizedTest
    @CsvSource({"/summary,OPERATOR", "/entries,INSPECTOR", "/failed-legs,ADMIN", "/failed-legs,BUYER",
            "/contracts/" + CONTRACT + ",ARBITRATOR"})
    void otherRolesAreForbidden(String path, String role) throws Exception {
        mvc.perform(as(path, role, BUYER)).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"size=0", "size=101", "page=-1", "page=10001", "direction=UP", "contractId=1", "from=today",
            "from=2026-12-02T00:00:00Z&to=2026-12-01T00:00:00Z"})
    void badParametersAre400(String query) throws Exception {
        mvc.perform(as("/entries?" + query, "BUYER", BUYER)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
    }

    @Test
    void entriesNeedTheBank() throws Exception {
        when(ledger.entriesOfParticipant(any(), any(), any())).thenThrow(new BankLedgerUnavailableException("503", null));
        mvc.perform(as("/entries", "BUYER", BUYER)).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("BANK_LEDGER_UNAVAILABLE"));
    }

    private JsonNode ok(String path, String role, String user) throws Exception {
        return mapper.readTree(mvc.perform(as(path, role, user)).andExpect(status().isOk()).andReturn().getResponse()
                .getContentAsByteArray());
    }

    private static MockHttpServletRequestBuilder as(String path, String role, String user) {
        return get(ESCROWS + path).header("X-Gateway-Secret", "gateway-secret").header("X-User-Id", user)
                .header("X-User-Role", role);
    }

    private static StatementLedgerEntry entry(String at, String contract, String type, String amount) {
        return new StatementLedgerEntry(UUID.randomUUID(), Instant.parse(at), UUID.fromString(contract), null,
                UUID.fromString(BUYER), type,
                type.contains("MILESTONE") ? "MILESTONE_PAYMENT" : "BUYER_DEPOSIT", new BigDecimal(amount), null);
    }
}
