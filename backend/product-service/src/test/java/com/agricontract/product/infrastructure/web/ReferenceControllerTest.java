package com.agricontract.product.infrastructure.web;

import com.agricontract.product.application.dto.BusinessDay;
import com.agricontract.product.application.dto.ListingSuggestion;
import com.agricontract.product.application.dto.PlatformStats;
import com.agricontract.product.application.dto.ProvinceRow;
import com.agricontract.product.application.usecase.*;
import com.agricontract.product.infrastructure.config.SecurityConfig;
import com.agricontract.product.infrastructure.contract.FrozenSchemas;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Public reference reads (#901): no sign-in, frozen shapes. */
@WebMvcTest({ReferenceController.class, ListingController.class})
@Import(SecurityConfig.class)
@TestPropertySource(properties = {"gateway.internal-secret=gw-secret", "service.internal-secret=svc-secret"})
class ReferenceControllerTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @MockBean private ReferenceDataUseCase referenceData;
    @MockBean private SuggestListingsUseCase suggestListingsUseCase;
    // the rest of ListingController
    @MockBean private CreateListingUseCase createListingUseCase;
    @MockBean private UpdateListingUseCase updateListingUseCase;
    @MockBean private GetListingUseCase getListingUseCase;
    @MockBean private ListActiveListingsUseCase listActiveListingsUseCase;
    @MockBean private GetSellerListingsUseCase getSellerListingsUseCase;
    @MockBean private CloseListingUseCase closeListingUseCase;
    @MockBean private ReopenListingUseCase reopenListingUseCase;
    @MockBean private ListSavedListingsUseCase listSavedListingsUseCase;
    @MockBean private SaveListingUseCase saveListingUseCase;
    @MockBean private UnsaveListingUseCase unsaveListingUseCase;

    private JsonNode getJson(String path) throws Exception {
        return objectMapper.readTree(mockMvc.perform(get(path).header("X-Gateway-Secret", "gw-secret"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8));
    }

    @Test
    void provinces_anonymous_frozenRows() throws Exception {
        when(referenceData.provinces()).thenReturn(List.of(new ProvinceRow("DAK_LAK", "Đắk Lắk")));

        JsonNode rows = getJson("/api/v1/reference/provinces");

        assertThat(rows).hasSize(1);
        FrozenSchemas.assertApiSchema(FrozenSchemas.SUPPLEMENTARY_API, "ProvinceRow", rows.get(0));
        assertThat(rows.get(0).get("name").asText()).isEqualTo("Đắk Lắk");
    }

    @Test
    void businessDays_anonymous_frozenRows_andBadDates400() throws Exception {
        LocalDate from = LocalDate.of(2026, 9, 1);
        when(referenceData.businessDays(from, from.plusDays(1))).thenReturn(List.of(
                new BusinessDay(from, false), new BusinessDay(from.plusDays(1), false)));

        JsonNode rows = getJson("/api/v1/reference/business-days?from=2026-09-01&to=2026-09-02");

        FrozenSchemas.assertApiSchema(FrozenSchemas.SUPPLEMENTARY_API, "BusinessDay", rows.get(0));
        assertThat(rows.get(0).get("date").asText()).isEqualTo("2026-09-01");
        mockMvc.perform(get("/api/v1/reference/business-days?from=2026-09-01").header("X-Gateway-Secret", "gw-secret"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/reference/business-days?from=1-9-2026&to=2026-09-02")
                        .header("X-Gateway-Secret", "gw-secret"))
                .andExpect(status().isBadRequest());
        when(referenceData.businessDays(from, from.plusDays(400)))
                .thenThrow(new IllegalArgumentException("too long"));
        mockMvc.perform(get("/api/v1/reference/business-days?from=2026-09-01&to=" + from.plusDays(400))
                        .header("X-Gateway-Secret", "gw-secret"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void stats_anonymous_frozen() throws Exception {
        when(referenceData.platformStats()).thenReturn(
                new PlatformStats(12, 5, 3, Instant.parse("2026-12-20T03:00:00Z")));

        FrozenSchemas.assertApiSchema(FrozenSchemas.SUPPLEMENTARY_API, "PlatformStats",
                getJson("/api/v1/public/stats"));
    }

    @Test
    void suggestions_anonymous_andBadQ400() throws Exception {
        when(suggestListingsUseCase.execute("ro")).thenReturn(List.of(
                new ListingSuggestion("Ca phe Robusta", ListingSuggestion.Kind.PRODUCT)));

        JsonNode rows = getJson("/api/v1/listings/suggestions?q=ro");

        assertThat(rows.get(0).get("text").asText()).isEqualTo("Ca phe Robusta");
        assertThat(rows.get(0).get("kind").asText()).isEqualTo("PRODUCT");
        assertThat(rows.get(0).fieldNames()).toIterable().containsExactlyInAnyOrder("text", "kind");
        verify(suggestListingsUseCase).execute("ro");
        when(suggestListingsUseCase.execute("r")).thenThrow(new IllegalArgumentException("short"));
        mockMvc.perform(get("/api/v1/listings/suggestions?q=r").header("X-Gateway-Secret", "gw-secret"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/listings/suggestions").header("X-Gateway-Secret", "gw-secret"))
                .andExpect(status().isBadRequest());
    }
}
