package com.agricontract.escrow.infrastructure.web;

import com.agricontract.escrow.application.dto.StatementLedgerEntry;
import com.agricontract.escrow.application.exception.BankLedgerUnavailableException;
import com.agricontract.escrow.application.port.BankLedgerReader;
import com.agricontract.escrow.application.usecase.ListParticipantStatementUseCase;
import com.agricontract.escrow.domain.repository.EscrowContractRepository;
import com.agricontract.escrow.infrastructure.config.ClockConfig;
import com.agricontract.escrow.infrastructure.config.DocumentSigningConfig;
import com.agricontract.escrow.infrastructure.config.SecurityConfig;
import com.agricontract.escrow.infrastructure.contract.FrozenSchemas;
import com.agricontract.pdfsigning.PdfSignatureVerifier;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(EscrowStatementController.class)
@Import({SecurityConfig.class, ListParticipantStatementUseCase.class, EscrowStatementPdf.class,
        DocumentSigningConfig.class, ClockConfig.class})
@TestPropertySource(properties = "gateway.internal-secret=gateway-secret")
class EscrowStatementControllerTest {

    private static final String PATH = "/api/v1/escrows/statements";
    private static final UUID CALLER = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID CONTRACT = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final UUID MILESTONE = UUID.fromString("00000000-0000-0000-0000-000000000003");
    private static final UUID REMEDY = UUID.fromString("00000000-0000-0000-0000-000000000004");
    private static final String FROM = "2026-10-01T07:00:00+07:00";
    private static final String TO = "2026-11-01T00:00:00Z";
    private static final Instant START = Instant.parse("2026-10-01T00:00:00Z");
    private static final Instant END = Instant.parse(TO);

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper mapper;

    @MockBean
    private BankLedgerReader ledger;

    @MockBean
    private EscrowContractRepository contracts;

    @Test
    void exportsExactlyTheBuyersLedgerRowsUsingTheAuthenticatedParticipant() throws Exception {
        when(ledger.entriesOfParticipant(CALLER, START, END)).thenReturn(List.of(
                new StatementLedgerEntry(UUID.randomUUID(), Instant.parse("2026-10-08T18:30:00Z"), CONTRACT, null, CALLER,
                        "LOCK_BUYER_DEPOSIT", "BUYER_DEPOSIT", new BigDecimal("125000"), null),
                new StatementLedgerEntry(UUID.randomUUID(), Instant.parse("2026-10-11T05:30:15Z"), CONTRACT, MILESTONE, CALLER,
                        "REFUND_TO_BUYER", "MILESTONE_PAYMENT", new BigDecimal("123456.70"), REMEDY)));

        String expected = "\uFEFFcreated_at,contract_id,milestone_id,entry_type,fund_type,direction,amount,remedy_decision_id\r\n"
                + "2026-10-09T01:30:00+07:00," + CONTRACT + ",,LOCK_BUYER_DEPOSIT,BUYER_DEPOSIT,LOCKED,125000.00,\r\n"
                + "2026-10-11T12:30:15+07:00," + CONTRACT + "," + MILESTONE
                + ",REFUND_TO_BUYER,MILESTONE_PAYMENT,IN,123456.70," + REMEDY + "\r\n";

        mvc.perform(statement("BUYER").param("from", FROM).param("to", TO)
                        .param("participantId", CONTRACT.toString()).accept("text/csv"))
                .andExpect(status().isOk())
                .andExpect(content().contentType("text/csv;charset=UTF-8"))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"agricontract-statement-" + FROM + "-" + TO + ".csv\""))
                .andExpect(content().bytes(expected.getBytes(StandardCharsets.UTF_8)));
        verify(ledger).entriesOfParticipant(CALLER, START, END);
    }

    @Test
    void exportsTheSeizureOfTheCallersDepositAsMoneyGoingOut() throws Exception {
        UUID seller = UUID.fromString("00000000-0000-0000-0000-000000000005");
        when(contracts.findWithSeizurePaidToOther(CALLER.toString())).thenReturn(List.of(CONTRACT.toString()));
        when(ledger.entriesOfContract(CONTRACT, START, END)).thenReturn(List.of(
                new StatementLedgerEntry(UUID.randomUUID(), Instant.parse("2026-10-12T03:00:00Z"), CONTRACT, null,
                        seller, "DEPOSIT_FORFEITURE", "BUYER_DEPOSIT", new BigDecimal("50000000"), REMEDY)));

        String csv = new String(mvc.perform(statement("BUYER").param("from", FROM).param("to", TO).accept("text/csv"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray(), StandardCharsets.UTF_8);

        assertThat(csv).endsWith("2026-10-12T10:00:00+07:00," + CONTRACT
                + ",,DEPOSIT_FORFEITURE,BUYER_DEPOSIT,OUT,50000000.00," + REMEDY + "\r\n");
    }

    @Test
    void returnsASignedPdfWhenAsked_andCsvForABrowserThatTakesAnything() throws Exception {
        byte[] pdf = mvc.perform(statement("SELLER").param("from", FROM).param("to", TO).accept("application/pdf"))
                .andExpect(status().isOk())
                .andExpect(content().contentType(MediaType.APPLICATION_PDF))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"agricontract-statement-" + FROM + "-" + TO + ".pdf\""))
                .andReturn().getResponse().getContentAsByteArray();
        assertThat(new PdfSignatureVerifier().verify(pdf).valid()).isTrue();

        for (String accept : List.of("*/*", "application/json, text/plain, */*")) {
            mvc.perform(statement("SELLER").param("from", FROM).param("to", TO).header(HttpHeaders.ACCEPT, accept))
                    .andExpect(status().isOk())
                    .andExpect(content().contentType("text/csv;charset=UTF-8"));
        }
    }

    @Test
    void rejectsTheInspectorBeforeCallingBank() throws Exception {
        byte[] body = mvc.perform(statement("INSPECTOR").param("from", FROM).param("to", TO).accept("text/csv"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("FORBIDDEN"))
                .andReturn().getResponse().getContentAsByteArray();
        FrozenSchemas.assertApiSchema("ErrorEnvelope", mapper.readTree(body));
        verifyNoInteractions(ledger);
    }

    @Test
    void rejectsReversedBoundsBeforeCallingBank() throws Exception {
        mvc.perform(statement("BUYER").param("from", TO).param("to", FROM).accept("text/csv"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_ERROR"));
        verifyNoInteractions(ledger);
    }

    @Test
    void returnsAnErrorEnvelopeWithoutADownloadWhenBankIsUnavailable() throws Exception {
        when(ledger.entriesOfParticipant(CALLER, START, END))
                .thenThrow(new BankLedgerUnavailableException("bank ledger read answered 503", null));

        byte[] body = mvc.perform(statement("BUYER").param("from", FROM).param("to", TO).accept("text/csv"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(content().contentType(MediaType.APPLICATION_JSON))
                .andExpect(header().doesNotExist(HttpHeaders.CONTENT_DISPOSITION))
                .andExpect(jsonPath("$.code").value("BANK_LEDGER_UNAVAILABLE"))
                .andReturn().getResponse().getContentAsByteArray();
        FrozenSchemas.assertApiSchema("ErrorEnvelope", mapper.readTree(body));
    }

    private static MockHttpServletRequestBuilder statement(String role) {
        return get(PATH).header("X-Gateway-Secret", "gateway-secret")
                .header("X-User-Id", CALLER).header("X-User-Role", role);
    }
}
