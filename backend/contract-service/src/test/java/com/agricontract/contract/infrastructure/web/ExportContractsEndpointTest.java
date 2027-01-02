package com.agricontract.contract.infrastructure.web;

import com.agricontract.contract.application.dto.ContractPageView;
import com.agricontract.contract.application.dto.PagedResult;
import com.agricontract.contract.application.usecase.*;
import com.agricontract.contract.domain.model.consent.SignerRole;
import com.agricontract.contract.domain.model.vo.ContractStatus;
import com.agricontract.contract.domain.repository.ContractFilter;
import com.agricontract.contract.domain.repository.ContractSummary;
import com.agricontract.contract.infrastructure.terms.JcsTermsCanonicalizer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.matchesPattern;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class ExportContractsEndpointTest {

    private static final String LISTING = "00000000-0000-0000-0000-000000000001";
    private static final String OTHER = "00000000-0000-0000-0000-000000000002";
    private static final ContractFilter EVERYTHING_OF_ME =
            new ContractFilter("me", null, null, null, null, null, null, null, null);

    private final ListContractsUseCase list = mock(ListContractsUseCase.class);
    private final ExportContractsUseCase export = mock(ExportContractsUseCase.class);
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        ContractController controller = new ContractController(mock(CreateContractUseCase.class),
                mock(GetContractUseCase.class), list, export, mock(UpdateContractTermsUseCase.class),
                mock(WithdrawOfferUseCase.class), new JcsTermsCanonicalizer());
        mvc = MockMvcBuilders.standaloneSetup(controller).setControllerAdvice(new GlobalExceptionHandler()).build();
    }

    @Test
    void theFileOpensInExcelWithVietnameseTextAndNoFormulaFromTheOtherParty() throws Exception {
        when(export.execute(EVERYTHING_OF_ME)).thenReturn(List.of(
                row("c-1", "me", "Robusta Đắk Lắk, loại 1", "Công ty Tôi", "HTX \"Ánh Dương\""),
                row("c-2", "other", "Arabica", "=HYPERLINK(\"http://x\")", "Công ty Tôi")));

        byte[] body = mvc.perform(get("/api/v1/contracts/export").principal(as("BUYER")))
                .andExpect(status().isOk())
                .andExpect(content().contentType("text/csv;charset=UTF-8"))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                        matchesPattern("attachment; filename=\"hop-dong-\\d{4}-\\d{2}-\\d{2}\\.csv\"")))
                .andReturn().getResponse().getContentAsByteArray();

        assertThat(body).startsWith(0xEF, 0xBB, 0xBF);
        assertThat(new String(body, StandardCharsets.UTF_8)).isEqualTo("\uFEFFcontract_id,created_at,status,my_role,"
                + "product_name,buyer,seller,quantity,quantity_unit,unit_price,currency,delivery_deadline\r\n"
                + "c-1,2026-12-02T01:00:00+07:00,ACTIVE,BUYER,\"Robusta Đắk Lắk, loại 1\",Công ty Tôi,"
                + "\"HTX \"\"Ánh Dương\"\"\",2500.5,KG,95000.00,VND,2027-01-31\r\n"
                + "c-2,2026-12-02T01:00:00+07:00,ACTIVE,SELLER,Arabica,\"'=HYPERLINK(\"\"http://x\"\")\",Công ty Tôi,"
                + "2500.5,KG,95000.00,VND,2027-01-31\r\n");
    }

    @Test
    void everyFilterReachesTheListAndTheExportAlike() throws Exception {
        when(list.execute(any(), any())).thenReturn(new ContractPageView(
                new PagedResult<>(List.of(), 0, 20, 0, 0, true, true, true), java.util.Map.of()));
        ContractFilter expected = new ContractFilter("me", SignerRole.SELLER, ContractStatus.OFFERED, "cà phê",
                LISTING, OTHER, Instant.parse("2026-11-30T17:00:00Z"), Instant.parse("2026-12-31T17:00:00Z"), true);

        // the list takes days in Vietnam, both included; the export takes instants
        mvc.perform(get("/api/v1/contracts").principal(as("SELLER")).param("role", "SELLER").param("status", "OFFERED")
                .param("q", "cà phê").param("listingId", LISTING).param("counterpartyId", OTHER)
                .param("from", "2026-12-01").param("to", "2026-12-31").param("needsMySignature", "true"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/contracts/export").principal(as("SELLER")).param("role", "SELLER")
                .param("status", "OFFERED").param("q", "cà phê").param("listingId", LISTING)
                .param("counterpartyId", OTHER).param("from", "2026-12-01T00:00:00+07:00")
                .param("to", "2026-12-31T17:00:00Z").param("needsMySignature", "true"))
                .andExpect(status().isOk());

        verify(list).execute(eq(expected), any());
        verify(export).execute(expected);
    }

    @Test
    void staffCannotListOrExport_andABadFilterIs400() throws Exception {
        for (String role : List.of("ADMIN", "OPERATOR", "ARBITRATOR", "INSPECTOR")) {
            mvc.perform(get("/api/v1/contracts/export").principal(as(role))).andExpect(status().isForbidden());
            mvc.perform(get("/api/v1/contracts").principal(as(role))).andExpect(status().isForbidden());
        }
        for (String[] bad : List.of(new String[]{"status", "CANCELLED"}, new String[]{"role", "ADMIN"},
                new String[]{"listingId", "x"}, new String[]{"from", "2026-12-01"},
                new String[]{"q", "x".repeat(101)})) {
            mvc.perform(get("/api/v1/contracts/export").principal(as("BUYER")).param(bad[0], bad[1]))
                    .andExpect(status().isBadRequest());
        }
        verifyNoInteractions(export);
    }

    private static ContractSummary row(String id, String buyerId, String product, String buyer, String seller) {
        return new ContractSummary(id, Instant.parse("2026-12-01T18:00:00Z"), ContractStatus.ACTIVE, buyerId, product,
                buyer, seller, new BigDecimal("2500.500"), "KG", new BigDecimal("95000.00"), "VND",
                LocalDate.of(2027, 1, 31));
    }

    private static UsernamePasswordAuthenticationToken as(String role) {
        return new UsernamePasswordAuthenticationToken("me", null,
                List.of(new SimpleGrantedAuthority("ROLE_" + role)));
    }
}
