package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.BusinessDay;
import com.agricontract.product.application.dto.CoffeeQualitySpecDto;
import com.agricontract.product.application.dto.CreateListingRequest;
import com.agricontract.product.application.dto.ListingResponse;
import com.agricontract.product.application.dto.ListingSearchQuery;
import com.agricontract.product.application.dto.ListingSearchResult;
import com.agricontract.product.application.dto.ListingSuggestion;
import com.agricontract.product.application.dto.PlatformStats;
import com.agricontract.product.application.dto.ProvinceRow;
import com.agricontract.product.application.dto.ReleaseListingReservationRequest;
import com.agricontract.product.application.dto.ReputationLookup;
import com.agricontract.product.application.dto.ListingCaller;
import com.agricontract.product.application.dto.ReserveListingQuantityRequest;
import com.agricontract.product.application.dto.SellerListingPage;
import com.agricontract.product.application.dto.UserEligibility;
import com.agricontract.product.application.port.SellerReputationPort;
import com.agricontract.product.application.port.TransactionRunner;
import com.agricontract.product.application.port.UserContactPort;
import com.agricontract.product.application.port.UserEligibilityPort;
import com.agricontract.product.common.exception.IdempotencyKeyReusedException;
import com.agricontract.product.common.exception.ListingNotFoundException;
import com.agricontract.product.common.exception.NotListingSellerException;
import com.agricontract.product.common.exception.OfferedQuantityBelowReservedException;
import com.agricontract.product.common.exception.PlotNotEligibleException;
import com.agricontract.product.common.exception.PlotNotOwnedException;
import com.agricontract.product.common.exception.ReservationConflictException;
import com.agricontract.product.domain.model.Listing;
import com.agricontract.product.domain.model.vo.*;
import com.agricontract.product.domain.model.vo.ListingModerationAction;
import com.agricontract.product.domain.model.vo.ListingStatus;
import com.agricontract.product.domain.repository.ListingRepository;
import com.agricontract.product.domain.repository.PageQuery;
import com.agricontract.product.domain.repository.ReservationRepository;
import com.agricontract.product.domain.repository.SellerListingFilter;
import com.agricontract.product.infrastructure.config.BusinessCalendarConfiguration;
import com.agricontract.product.infrastructure.config.ClockConfig;
import com.agricontract.product.infrastructure.messaging.OutboxListingChangePublisher;
import com.agricontract.product.infrastructure.messaging.OutboxListingModerationNotifier;
import com.agricontract.product.infrastructure.persistence.SpringTransactionRunner;
import com.agricontract.product.infrastructure.persistence.mapper.ListingMapperImpl;
import com.agricontract.product.infrastructure.persistence.mapper.PlotRegistryMapperImpl;
import com.agricontract.product.infrastructure.persistence.mapper.ReservationMapperImpl;
import com.agricontract.product.infrastructure.persistence.repository.ListingEditKeyRepositoryImpl;
import com.agricontract.product.infrastructure.persistence.repository.ListingModerationRepositoryImpl;
import com.agricontract.product.infrastructure.persistence.repository.ListingRepositoryImpl;
import com.agricontract.product.infrastructure.persistence.repository.MarketplaceStatsRepositoryImpl;
import com.agricontract.product.infrastructure.persistence.repository.PlotRegistryRepositoryImpl;
import com.agricontract.product.infrastructure.persistence.repository.PlotReviewRepositoryImpl;
import com.agricontract.product.infrastructure.persistence.repository.ReservationRepositoryImpl;
import com.agricontract.product.infrastructure.persistence.repository.SavedListingRepositoryImpl;
import com.agricontract.product.testsupport.GoodsFixtures;
import com.agricontract.product.testsupport.PlotFixtures;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;

/** listProvinces, listBusinessDays, getPlatformStats and suggestListings on real MySQL (#901). */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({OutboxListingChangePublisher.class, ListingRepositoryImpl.class,
        ReservationRepositoryImpl.class, PlotRegistryRepositoryImpl.class,
        ListingEditKeyRepositoryImpl.class, ListingMapperImpl.class, ReservationMapperImpl.class,
        PlotRegistryMapperImpl.class, SpringTransactionRunner.class, ClockConfig.class,
        BusinessCalendarConfiguration.class, MarketplaceStatsRepositoryImpl.class, ReferenceDataUseCaseImpl.class,
        SuggestListingsUseCaseImpl.class, ListingModerationRepositoryImpl.class, OutboxListingModerationNotifier.class,
        ModerateListingUseCaseImpl.class, ReferenceDataIntegrationTest.Json.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers(disabledWithoutDocker = true)
class ReferenceDataIntegrationTest {

    @Container
    @ServiceConnection
    static MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.0");

    @TestConfiguration
    static class Json {
        @Bean
        ObjectMapper objectMapper() {
            return new ObjectMapper().findAndRegisterModules();
        }
    }

    @Autowired private ReferenceDataUseCase referenceData;
    @Autowired private SuggestListingsUseCase suggest;
    @Autowired private ModerateListingUseCase moderate;
    @Autowired private ListingRepository listingRepository;
    @Autowired private JdbcTemplate jdbcTemplate;
    @MockBean private UserContactPort userContactPort;

    @BeforeEach
    void setUp() {
        jdbcTemplate.update("DELETE FROM product_domain_events");
        PlotFixtures.deletePlotsAndListings(jdbcTemplate);
        PlotFixtures.insertRegistryEntry(jdbcTemplate, "plot-a", "seller-a");
        PlotFixtures.insertRegistryEntry(jdbcTemplate, "plot-b", "seller-b");
        jdbcTemplate.update("UPDATE plot_registry_entry SET declared_province = 'LAM_DONG' "
                + "WHERE registry_entry_id = 'plot-b'");
        PlotFixtures.insertRegistryEntry(jdbcTemplate, "plot-c", "seller-c");
        jdbcTemplate.update("UPDATE plot_registry_entry SET declared_province = 'GIA_LAI' "
                + "WHERE registry_entry_id = 'plot-c'");
        when(userContactPort.getEmail(anyString())).thenReturn("seller@example.com");
    }

    private void listing(String id, String sellerId, String plotId, String productName) {
        listingRepository.save(Listing.create(new ListingId(id), sellerId, new ProductId("product-1"), productName,
                "https://cdn.test/cover.jpg", new BigDecimal("50000"), new BigDecimal("1000"),
                new BigDecimal("50000.00"), List.of(PlotFixtures.listingPlot(plotId)),
                GoodsFixtures.coffeeGoods()));
    }

    @Test
    void stats_countOnlyListingsABuyerCanReserveFromNow() {
        listing("l-1", "seller-a", "plot-a", "Ca phe Robusta");
        listing("l-2", "seller-a", "plot-a", "Ca phe Robusta loai 1");
        listing("l-3", "seller-b", "plot-b", "Ca phe Arabica");
        listing("l-4", "seller-c", "plot-c", "Ca phe Culi");
        jdbcTemplate.update("UPDATE listings SET status = 'CLOSED', close_reason = 'SELLER_CLOSED' "
                + "WHERE listing_id = 'l-3'");
        moderate.execute("operator-1", "l-4", "k-1", ListingModerationAction.SUSPEND, "Sai anh");

        PlatformStats stats = referenceData.platformStats();

        assertThat(stats.availableListings()).isEqualTo(2);
        assertThat(stats.sellersWithListings()).isEqualTo(1);
        assertThat(stats.provinces()).isEqualTo(1);
        assertThat(stats.asOf()).isNotNull();
    }

    @Test
    void suggestions_productsThenRegions_openOnly_atMostTen() {
        listing("l-1", "seller-a", "plot-a", "Ca phe Robusta");
        listing("l-2", "seller-a", "plot-a", "Ca phe Robusta");
        listing("l-3", "seller-b", "plot-b", "Robusta 100%");
        listing("l-4", "seller-c", "plot-c", "Robusta dong");
        jdbcTemplate.update("UPDATE listings SET status = 'CLOSED', close_reason = 'SELLER_CLOSED' "
                + "WHERE listing_id = 'l-4'");

        assertThat(suggest.execute("ROBUSTA")).containsExactly(
                new ListingSuggestion("Ca phe Robusta", ListingSuggestion.Kind.PRODUCT),
                new ListingSuggestion("Robusta 100%", ListingSuggestion.Kind.PRODUCT));
        assertThat(suggest.execute("dak lak")).containsExactly(
                new ListingSuggestion("Buon Ma Thuot, Dak Lak", ListingSuggestion.Kind.REGION));
        assertThat(suggest.execute("0%")).containsExactly(
                new ListingSuggestion("Robusta 100%", ListingSuggestion.Kind.PRODUCT));
        assertThat(suggest.execute("zz")).isEmpty();
        for (int i = 0; i < 12; i++) {
            listing("m-" + i, "seller-a", "plot-a", "Ca phe so " + (10 + i));
        }
        assertThat(suggest.execute("ca phe")).hasSize(10);
        assertThatThrownBy(() -> suggest.execute("c")).isInstanceOf(IllegalArgumentException.class);
    }

    // #836: organization names come after products and regions, only from listings a buyer can reserve from
    @Test
    void suggestions_sellerOrganizations_openOnly_afterProductsAndRegions() {
        listing("l-1", "seller-a", "plot-a", "Ca phe Ea Tu");
        listing("l-2", "seller-a", "plot-a", "Ca phe Robusta");
        listing("l-3", "seller-b", "plot-b", "Ca phe Arabica");
        listing("l-4", "seller-c", "plot-c", "Ca phe Culi");
        jdbcTemplate.update("UPDATE listings SET seller_org_name = 'HTX Ea Tu' WHERE listing_id IN ('l-1', 'l-2')");
        jdbcTemplate.update("UPDATE listings SET seller_org_name = 'Cty Ea Tul', status = 'CLOSED', "
                + "close_reason = 'SELLER_CLOSED' WHERE listing_id = 'l-3'");
        jdbcTemplate.update("UPDATE listings SET seller_org_name = 'Cty Ea Tung' WHERE listing_id = 'l-4'");
        moderate.execute("operator-1", "l-4", "k-1", ListingModerationAction.SUSPEND, "Sai anh");

        assertThat(suggest.execute("ea tu")).containsExactly(
                new ListingSuggestion("Ca phe Ea Tu", ListingSuggestion.Kind.PRODUCT),
                new ListingSuggestion("HTX Ea Tu", ListingSuggestion.Kind.SELLER));
    }

    @Test
    void provinces_all34_sortedByVietnameseName() {
        List<ProvinceRow> rows = referenceData.provinces();

        assertThat(rows).hasSize(34);
        assertThat(rows.get(0)).isEqualTo(new ProvinceRow("AN_GIANG", "An Giang"));
        assertThat(rows).contains(new ProvinceRow("DAK_LAK", "Đắk Lắk"),
                new ProvinceRow("HO_CHI_MINH", "TP. Hồ Chí Minh"));
    }

    @Test
    void businessDays_weekendsAndConfiguredHolidays_atMost366Days() {
        List<BusinessDay> days = referenceData.businessDays(LocalDate.of(2026, 8, 31), LocalDate.of(2026, 9, 6));

        assertThat(days).containsExactly(
                new BusinessDay(LocalDate.of(2026, 8, 31), true),
                new BusinessDay(LocalDate.of(2026, 9, 1), false),
                new BusinessDay(LocalDate.of(2026, 9, 2), false),
                new BusinessDay(LocalDate.of(2026, 9, 3), true),
                new BusinessDay(LocalDate.of(2026, 9, 4), true),
                new BusinessDay(LocalDate.of(2026, 9, 5), false),
                new BusinessDay(LocalDate.of(2026, 9, 6), false));
        assertThat(referenceData.businessDays(LocalDate.of(2026, 1, 1), LocalDate.of(2027, 1, 2))).hasSize(367);
        assertThatThrownBy(() -> referenceData.businessDays(LocalDate.of(2026, 1, 1), LocalDate.of(2027, 1, 3)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> referenceData.businessDays(LocalDate.of(2026, 2, 1), LocalDate.of(2026, 1, 1)))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
