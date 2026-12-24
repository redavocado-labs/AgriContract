package com.agricontract.product.infrastructure.web;

import com.agricontract.product.application.dto.ListingResponse;
import com.agricontract.product.application.dto.ListingSearchItem;
import com.agricontract.product.application.dto.ListingSearchQuery;
import com.agricontract.product.application.dto.ListingSearchResult;
import com.agricontract.product.application.dto.PagedResult;
import com.agricontract.product.application.dto.ReputationStatus;
import com.agricontract.product.application.dto.ReputationViewer;
import com.agricontract.product.application.dto.SellerReputation;
import com.agricontract.product.application.usecase.CloseListingUseCase;
import com.agricontract.product.application.usecase.CreateListingUseCase;
import com.agricontract.product.application.usecase.GetListingUseCase;
import com.agricontract.product.application.usecase.GetSellerListingsUseCase;
import com.agricontract.product.application.usecase.SuggestListingsUseCase;
import com.agricontract.product.application.usecase.UnsaveListingUseCase;
import com.agricontract.product.application.usecase.SaveListingUseCase;
import com.agricontract.product.application.usecase.ListSavedListingsUseCase;
import com.agricontract.product.application.usecase.ReopenListingUseCase;
import com.agricontract.product.application.usecase.UpdateListingUseCase;
import com.agricontract.product.application.usecase.ListActiveListingsUseCase;
import com.agricontract.product.common.exception.ReputationSignInRequiredException;
import com.agricontract.product.domain.model.vo.CoffeeType;
import com.agricontract.product.domain.model.vo.Province;
import com.agricontract.product.domain.repository.ListingFacets;
import com.agricontract.product.domain.repository.ListingSearchFilter;
import com.agricontract.product.infrastructure.config.SecurityConfig;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Boundary of searchListings: public, viewer from the authenticated principal only, the listing fields unchanged
 * with sellerReputation beside them, and reputationStatus on the page.
 */
@WebMvcTest(ListingController.class)
@Import(SecurityConfig.class)
@TestPropertySource(properties = {"gateway.internal-secret=gw-secret", "service.internal-secret=svc-secret"})
class ListingSearchControllerTest {

    @Autowired private MockMvc mockMvc;
    @MockBean private ListActiveListingsUseCase listActiveListingsUseCase;
    @MockBean private GetListingUseCase getListingUseCase;
    @MockBean private CreateListingUseCase createListingUseCase;
    @MockBean private GetSellerListingsUseCase getSellerListingsUseCase;
    @MockBean private UpdateListingUseCase updateListingUseCase;
    @MockBean private CloseListingUseCase closeListingUseCase;
    @MockBean private ReopenListingUseCase reopenListingUseCase;
    @MockBean private ListSavedListingsUseCase listSavedListingsUseCase;
    @MockBean private SaveListingUseCase saveListingUseCase;
    @MockBean private UnsaveListingUseCase unsaveListingUseCase;
    @MockBean private SuggestListingsUseCase suggestListingsUseCase;

    private static ListingSearchResult result(SellerReputation reputation, ReputationStatus status) {
        ListingResponse listing = ListingResponse.builder().listingId("listing-1").sellerId("seller-1")
                .productName("Ca phe Robusta").listingVersionToken("token-1").build();
        return new ListingSearchResult(new PagedResult<>(List.of(new ListingSearchItem(listing, reputation)), 1, 1),
                status);
    }

    private ListingSearchQuery captured() {
        ArgumentCaptor<ListingSearchQuery> query = ArgumentCaptor.forClass(ListingSearchQuery.class);
        verify(listActiveListingsUseCase).execute(query.capture());
        return query.getValue();
    }

    @Test
    void anonymous_searchesWithoutViewer() throws Exception {
        when(listActiveListingsUseCase.execute(any()))
                .thenReturn(result(null, ReputationStatus.SIGN_IN_REQUIRED));

        mockMvc.perform(get("/api/v1/listings").header("X-Gateway-Secret", "gw-secret"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].listingId").value("listing-1"))
                .andExpect(jsonPath("$.content[0].sellerReputation").isEmpty())
                .andExpect(jsonPath("$.reputationStatus").value("SIGN_IN_REQUIRED"))
                .andExpect(jsonPath("$.totalElements").value(1));

        assertThat(captured().viewer()).isNull();
    }

    @Test
    void signedIn_viewerComesFromThePrincipal_andReputationSitsBesideTheListingFields() throws Exception {
        when(listActiveListingsUseCase.execute(any()))
                .thenReturn(result(new SellerReputation(88, false), ReputationStatus.AVAILABLE));

        mockMvc.perform(get("/api/v1/listings").param("minSellerScore", "80").param("size", "10")
                        .header("X-Gateway-Secret", "gw-secret")
                        .header("X-User-Id", "buyer-1").header("X-User-Role", "BUYER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].listingId").value("listing-1"))
                .andExpect(jsonPath("$.content[0].listingVersionToken").value("token-1"))
                .andExpect(jsonPath("$.content[0].listing").doesNotExist())
                .andExpect(jsonPath("$.content[0].sellerReputation.score").value(88))
                .andExpect(jsonPath("$.content[0].sellerReputation.locked").value(false))
                .andExpect(jsonPath("$.content[0].sellerReputation.lockHistory").doesNotExist())
                .andExpect(jsonPath("$.reputationStatus").value("AVAILABLE"))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(10));

        ListingSearchQuery query = captured();
        assertThat(query.viewer()).isEqualTo(new ReputationViewer("buyer-1", List.of("BUYER")));
        assertThat(query.minSellerScore()).isEqualTo(80);
    }

    // #987: the contract has no sortBy; a free field name used to reach Sort.by and answer 500. It is ignored now.
    @Test
    void sortByAndSortDirection_areIgnored() throws Exception {
        when(listActiveListingsUseCase.execute(any())).thenReturn(result(null, ReputationStatus.SIGN_IN_REQUIRED));

        mockMvc.perform(get("/api/v1/listings").param("sortBy", "x").param("sortDirection", "sideways")
                        .param("page", "1").param("size", "5")
                        .header("X-Gateway-Secret", "gw-secret"))
                .andExpect(status().isOk());

        assertThat(captured().page()).isEqualTo(com.agricontract.product.domain.repository.PageQuery.of(1, 5));
    }

    @Test
    void reputationOutage_isStill200() throws Exception {
        when(listActiveListingsUseCase.execute(any())).thenReturn(result(null, ReputationStatus.UNAVAILABLE));

        mockMvc.perform(get("/api/v1/listings").param("minSellerScore", "80")
                        .header("X-Gateway-Secret", "gw-secret")
                        .header("X-User-Id", "buyer-1").header("X-User-Role", "BUYER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].listingId").value("listing-1"))
                .andExpect(jsonPath("$.reputationStatus").value("UNAVAILABLE"));
    }

    @Test
    void anonymous_reputationFilter_is401() throws Exception {
        when(listActiveListingsUseCase.execute(any())).thenThrow(new ReputationSignInRequiredException());

        mockMvc.perform(get("/api/v1/listings").param("minSellerScore", "80")
                        .header("X-Gateway-Secret", "gw-secret"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void sellerOrganizationId_isPassedLowercased_andMustBeAUuid() throws Exception {
        when(listActiveListingsUseCase.execute(any()))
                .thenReturn(result(new SellerReputation(88, false), ReputationStatus.AVAILABLE));

        mockMvc.perform(get("/api/v1/listings").param("sellerOrganizationId", "6F1C2A5E-0000-4000-8000-000000000001")
                        .header("X-Gateway-Secret", "gw-secret"))
                .andExpect(status().isOk());
        assertThat(captured().filter().sellerOrganizationId()).isEqualTo("6f1c2a5e-0000-4000-8000-000000000001");

        mockMvc.perform(get("/api/v1/listings").param("sellerOrganizationId", "not-a-uuid")
                        .header("X-Gateway-Secret", "gw-secret"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void minSellerScore_outOfRange_is400() throws Exception {
        mockMvc.perform(get("/api/v1/listings").param("minSellerScore", "101")
                        .header("X-Gateway-Secret", "gw-secret"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/listings").param("minSellerScore", "-1")
                        .header("X-Gateway-Secret", "gw-secret"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(listActiveListingsUseCase);
    }

    // ---------- #901 filters, sort and facets ----------

    @Test
    void filters_reachTheUseCase_andFacetsMatchTheFrozenPage() throws Exception {
        when(listActiveListingsUseCase.execute(any())).thenReturn(result(null, ReputationStatus.SIGN_IN_REQUIRED)
                .withFacets(new ListingFacets(List.of(new ListingFacets.Count<>(Province.DAK_LAK, 3)),
                        List.of(new ListingFacets.Count<>(CoffeeType.ROBUSTA, 3)), new BigDecimal("52000"),
                        new BigDecimal("61000.5"))));

        mockMvc.perform(get("/api/v1/listings").header("X-Gateway-Secret", "gw-secret")
                        .param("q", "robusta").param("province", "DAK_LAK").param("coffeeType", "ROBUSTA")
                        .param("minPrice", "50000.00").param("maxPrice", "70000.00").param("minQuantityKg", "1000")
                        .param("availableBy", "2026-12-31").param("verifiedPlotsOnly", "true")
                        .param("sellerId", "seller-1").param("sort", "PRICE_ASC"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.facets.provinces[0].value").value("DAK_LAK"))
                .andExpect(jsonPath("$.facets.provinces[0].count").value(3))
                .andExpect(jsonPath("$.facets.minPrice").value("52000.00"))
                .andExpect(jsonPath("$.facets.maxPrice").value("61000.50"));

        assertThat(captured().filter()).isEqualTo(new ListingSearchFilter("robusta", Province.DAK_LAK,
                CoffeeType.ROBUSTA, new BigDecimal("50000.00"), new BigDecimal("70000.00"), new BigDecimal("1000"),
                LocalDate.of(2026, 12, 31), true, "seller-1", null, ListingSearchFilter.Sort.PRICE_ASC));
    }

    @Test
    void noFilters_defaultToNewest_andEmptyFacetPricesAreNull() throws Exception {
        when(listActiveListingsUseCase.execute(any())).thenReturn(result(null, ReputationStatus.SIGN_IN_REQUIRED)
                .withFacets(new ListingFacets(List.of(), List.of(), null, null)));

        mockMvc.perform(get("/api/v1/listings").header("X-Gateway-Secret", "gw-secret"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.facets.minPrice").value(nullValue()))
                .andExpect(jsonPath("$.facets.maxPrice").value(nullValue()))
                .andExpect(jsonPath("$.facets.provinces").isEmpty());

        assertThat(captured().filter()).isEqualTo(ListingSearchFilter.NONE);
    }

    @Test
    void badFilterValues_are400() throws Exception {
        for (String[] param : new String[][]{{"province", "ATLANTIS"}, {"coffeeType", "LIBERICA"},
                {"minPrice", "50000"}, {"maxPrice", "1.5"}, {"minQuantityKg", "-1"}, {"availableBy", "31/12/2026"},
                {"sort", "OLDEST"}, {"q", ""}}) {
            mockMvc.perform(get("/api/v1/listings").header("X-Gateway-Secret", "gw-secret")
                            .param(param[0], param[1]))
                    .andExpect(status().isBadRequest());
        }
        verifyNoInteractions(listActiveListingsUseCase);
    }
}
