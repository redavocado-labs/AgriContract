package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.CoffeeQualitySpecDto;
import com.agricontract.product.application.dto.CreateListingRequest;
import com.agricontract.product.application.dto.ListingResponse;
import com.agricontract.product.application.dto.ListingSearchQuery;
import com.agricontract.product.application.dto.ListingSearchResult;
import com.agricontract.product.application.dto.ReleaseListingReservationRequest;
import com.agricontract.product.application.dto.ReputationLookup;
import com.agricontract.product.application.dto.ListingCaller;
import com.agricontract.product.application.dto.ReserveListingQuantityRequest;
import com.agricontract.product.application.dto.SellerListingPage;
import com.agricontract.product.application.dto.UserEligibility;
import com.agricontract.product.application.port.SellerReputationPort;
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
import com.agricontract.product.domain.model.Product;
import com.agricontract.product.domain.model.vo.*;
import com.agricontract.product.domain.model.vo.CategoryId;
import com.agricontract.product.domain.model.vo.CoffeeQualitySpec;
import com.agricontract.product.domain.model.vo.CoffeeType;
import com.agricontract.product.domain.model.vo.Commodity;
import com.agricontract.product.domain.model.vo.ListingGoods;
import com.agricontract.product.domain.model.vo.ListingModerationAction;
import com.agricontract.product.domain.model.vo.ListingStatus;
import com.agricontract.product.domain.model.vo.Province;
import com.agricontract.product.domain.repository.ListingFacets;
import com.agricontract.product.domain.repository.ListingRepository;
import com.agricontract.product.domain.repository.ListingSearchFilter.Sort;
import com.agricontract.product.domain.repository.ListingSearchFilter;
import com.agricontract.product.domain.repository.PageQuery;
import com.agricontract.product.domain.repository.ProductRepository;
import com.agricontract.product.domain.repository.ReservationRepository;
import com.agricontract.product.domain.repository.SellerListingFilter;
import com.agricontract.product.infrastructure.config.ClockConfig;
import com.agricontract.product.infrastructure.messaging.OutboxListingChangePublisher;
import com.agricontract.product.infrastructure.messaging.OutboxListingModerationNotifier;
import com.agricontract.product.infrastructure.persistence.SpringTransactionRunner;
import com.agricontract.product.infrastructure.persistence.mapper.ListingMapperImpl;
import com.agricontract.product.infrastructure.persistence.mapper.PlotRegistryMapperImpl;
import com.agricontract.product.infrastructure.persistence.mapper.ProductMapper;
import com.agricontract.product.infrastructure.persistence.mapper.ReservationMapperImpl;
import com.agricontract.product.infrastructure.persistence.repository.ListingEditKeyRepositoryImpl;
import com.agricontract.product.infrastructure.persistence.repository.ListingModerationRepositoryImpl;
import com.agricontract.product.infrastructure.persistence.repository.ListingRepositoryImpl;
import com.agricontract.product.infrastructure.persistence.repository.PlotRegistryRepositoryImpl;
import com.agricontract.product.infrastructure.persistence.repository.PlotReviewRepositoryImpl;
import com.agricontract.product.infrastructure.persistence.repository.ProductRepositoryImpl;
import com.agricontract.product.infrastructure.persistence.repository.ReservationRepositoryImpl;
import com.agricontract.product.infrastructure.persistence.repository.SavedListingRepositoryImpl;
import com.agricontract.product.testsupport.GoodsFixtures;
import com.agricontract.product.testsupport.PlotFixtures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.math.BigDecimal;
import java.time.Instant;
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

/** searchListings filters, sort and facets, createdAt and imageUrls on real MySQL (#901). */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({OutboxListingChangePublisher.class, ListingRepositoryImpl.class,
        ReservationRepositoryImpl.class, PlotRegistryRepositoryImpl.class,
        ListingEditKeyRepositoryImpl.class, ListingMapperImpl.class, ReservationMapperImpl.class,
        PlotRegistryMapperImpl.class, SpringTransactionRunner.class, ClockConfig.class, ListingViews.class,
        PlotReviewRepositoryImpl.class, SavedListingRepositoryImpl.class, ListingSearchItems.class,
        ListActiveListingsUseCaseImpl.class, GetListingUseCaseImpl.class, ProductRepositoryImpl.class,
        ProductMapper.class, JacksonAutoConfiguration.class, ListingModerationRepositoryImpl.class,
        OutboxListingModerationNotifier.class, ModerateListingUseCaseImpl.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers(disabledWithoutDocker = true)
class ListingSearchIntegrationTest {

    @Container
    @ServiceConnection
    static MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.0");

    private static final PageQuery PAGE = PageQuery.of(0, 20);

    @Autowired private ListActiveListingsUseCase search;
    @Autowired private GetListingUseCase getListing;
    @Autowired private ModerateListingUseCase moderate;
    @Autowired private ListingRepository listingRepository;
    @Autowired private ProductRepository productRepository;
    @Autowired private JdbcTemplate jdbcTemplate;
    @MockBean private SellerReputationPort sellerReputationPort;
    @MockBean private UserContactPort userContactPort;

    @BeforeEach
    void setUp() {
        jdbcTemplate.update("DELETE FROM product_domain_events");
        PlotFixtures.deletePlotsAndListings(jdbcTemplate);
        jdbcTemplate.update("DELETE FROM products");
        productRepository.save(Product.create(new ProductId("product-1"), "Ca phe", "KG", "category-1",
                List.of("https://cdn.test/1.jpg", "https://cdn.test/2.jpg"), 2026, null, null));
        PlotFixtures.insertRegistryEntry(jdbcTemplate, "plot-low", "seller-a");
        jdbcTemplate.update("UPDATE plot_registry_entry SET geo_risk_level = 'LOW_RISK', "
                + "geo_verification_status = 'CHECKED' WHERE registry_entry_id = 'plot-low'");
        PlotFixtures.insertRegistryEntry(jdbcTemplate, "plot-high", "seller-b");
        jdbcTemplate.update("UPDATE plot_registry_entry SET geo_risk_level = 'HIGH_RISK', "
                + "geo_verification_status = 'CHECKED', declared_province = 'LAM_DONG' "
                + "WHERE registry_entry_id = 'plot-high'");
        PlotFixtures.insertRegistryEntry(jdbcTemplate, "plot-photo", "seller-c");
        jdbcTemplate.update("UPDATE plot_registry_entry SET geo_risk_level = 'INCONCLUSIVE', "
                + "geo_verification_status = 'CHECKED', declared_province = 'GIA_LAI', "
                + "field_photo_verified_at = UTC_TIMESTAMP(6) WHERE registry_entry_id = 'plot-photo'");
        when(sellerReputationPort.lookup(any())).thenReturn(new ReputationLookup(Map.of(), true));
        when(userContactPort.getEmail(anyString())).thenReturn("seller@example.com");

        // created in this order, so NEWEST is r-3, a-2, r-1
        listing("r-1", "seller-a", "plot-low", "Robusta Buon Ma Thuot", CoffeeType.ROBUSTA, "52000.00", "40000",
                LocalDate.of(2026, 12, 1), "Buon Ma Thuot, Dak Lak");
        listing("a-2", "seller-b", "plot-high", "Arabica Cau Dat", CoffeeType.ARABICA, "98000.50", "5000",
                LocalDate.of(2027, 2, 1), "Da Lat, Lam Dong");
        listing("r-3", "seller-c", "plot-photo", "Robusta 100% hat", CoffeeType.ROBUSTA, "61000.00", "20000",
                LocalDate.of(2026, 11, 1), "Chu Se, Gia Lai");
        // listings.created_at keeps whole seconds (V1), so set distinct times instead of waiting
        jdbcTemplate.update("UPDATE listings SET created_at = '2026-12-01 01:00:00' WHERE listing_id = 'r-1'");
        jdbcTemplate.update("UPDATE listings SET created_at = '2026-12-01 02:00:00' WHERE listing_id = 'a-2'");
        jdbcTemplate.update("UPDATE listings SET created_at = '2026-12-01 03:00:00' WHERE listing_id = 'r-3'");
    }

    private void listing(String id, String sellerId, String plotId, String name, CoffeeType type, String price,
                         String offered, LocalDate availableAt, String region) {
        ListingGoods goods = new ListingGoods(new CategoryId("category-1"), Commodity.COFFEE, 2026, "Nien vu 2026/27",
                List.of(), region, new CoffeeQualitySpec(type, new BigDecimal("12.5"), new BigDecimal("0.5"),
                new BigDecimal("5.0")), null, null, availableAt, null);
        listingRepository.save(Listing.create(new ListingId(id), sellerId, new ProductId("product-1"), name,
                "https://cdn.test/1.jpg", new BigDecimal(offered), new BigDecimal("1000"), new BigDecimal(price),
                List.of(PlotFixtures.listingPlot(plotId)), goods));
    }

    private static ListingSearchFilter filter(String q, Province province, CoffeeType type, String minPrice,
                                              String maxPrice, String minQuantity, LocalDate availableBy,
                                              boolean verifiedOnly, String sellerId, Sort sort) {
        return new ListingSearchFilter(q, province, type, minPrice == null ? null : new BigDecimal(minPrice),
                maxPrice == null ? null : new BigDecimal(maxPrice),
                minQuantity == null ? null : new BigDecimal(minQuantity), availableBy, verifiedOnly, sellerId, null, sort);
    }

    private List<String> ids(ListingSearchFilter filter) {
        return search.execute(new ListingSearchQuery(PAGE, null, null, filter)).page().content().stream()
                .map(item -> item.listing().listingId()).toList();
    }

    @Test
    void sort_newestByDefault_andByPrice_withStablePaging() {
        assertThat(ids(ListingSearchFilter.NONE)).containsExactly("r-3", "a-2", "r-1");
        assertThat(ids(filter(null, null, null, null, null, null, null, false, null, Sort.PRICE_ASC)))
                .containsExactly("r-1", "r-3", "a-2");
        assertThat(ids(filter(null, null, null, null, null, null, null, false, null, Sort.PRICE_DESC)))
                .containsExactly("a-2", "r-3", "r-1");
        ListingSearchResult second = search.execute(new ListingSearchQuery(PageQuery.of(1, 2), null, null,
                filter(null, null, null, null, null, null, null, false, null, Sort.PRICE_ASC)));
        assertThat(second.page().content()).extracting(item -> item.listing().listingId()).containsExactly("a-2");
        assertThat(second.page().totalElements()).isEqualTo(3);
    }

    @Test
    void eachFilter_inTheDatabase() {
        assertThat(ids(filter("ROBUSTA", null, null, null, null, null, null, false, null, null)))
                .containsExactly("r-3", "r-1");
        assertThat(ids(filter("lam dong", null, null, null, null, null, null, false, null, null)))
                .containsExactly("a-2");
        assertThat(ids(filter("0%", null, null, null, null, null, null, false, null, null)))
                .containsExactly("r-3");
        assertThat(ids(filter(null, Province.LAM_DONG, null, null, null, null, null, false, null, null)))
                .containsExactly("a-2");
        assertThat(ids(filter(null, null, CoffeeType.ARABICA, null, null, null, null, false, null, null)))
                .containsExactly("a-2");
        assertThat(ids(filter(null, null, null, "52000.01", "98000.50", null, null, false, null, null)))
                .containsExactly("r-3", "a-2");
        assertThat(ids(filter(null, null, null, null, null, "20000", null, false, null, null)))
                .containsExactly("r-3", "r-1");
        assertThat(ids(filter(null, null, null, null, null, null, LocalDate.of(2026, 12, 1), false, null, null)))
                .containsExactly("r-3", "r-1");
        assertThat(ids(filter(null, null, null, null, null, null, null, true, null, null)))
                .containsExactly("r-3", "r-1");
        assertThat(ids(filter(null, null, null, null, null, null, null, false, "seller-b", null)))
                .containsExactly("a-2");
        assertThat(ids(filter("robusta", Province.GIA_LAI, CoffeeType.ROBUSTA, null, null, null, null, true,
                "seller-c", null))).containsExactly("r-3");
    }

    // #836: suggestListings offers organization names, so picking one must find its listings
    @Test
    void q_matchesTheSellerOrganizationName_andAListingWithoutOneIsStillFoundByItsProductName() {
        jdbcTemplate.update("UPDATE listings SET seller_org_name = 'HTX Ea Tu' WHERE listing_id = 'a-2'");

        assertThat(ids(filter("htx ea", null, null, null, null, null, null, false, null, null)))
                .containsExactly("a-2");
        assertThat(ids(filter("robusta", null, null, null, null, null, null, false, null, null)))
                .containsExactly("r-3", "r-1");
    }

    @Test
    void closedAndSuspendedListings_neverMatch() {
        jdbcTemplate.update("UPDATE listings SET status = 'CLOSED', close_reason = 'SELLER_CLOSED' "
                + "WHERE listing_id = 'r-1'");
        moderate.execute("operator-1", "a-2", "k-1", ListingModerationAction.SUSPEND, "Sai anh");

        assertThat(ids(ListingSearchFilter.NONE)).containsExactly("r-3");
        ListingFacets facets = search.execute(new ListingSearchQuery(PAGE, null, null)).facets();
        assertThat(facets.provinces()).containsExactly(new ListingFacets.Count<>(Province.GIA_LAI, 1));
    }

    // D132 (#836): one more filter of the same search, so the other filters, the facets and D158 still apply
    @Test
    void sellerOrganization_combinesWithOtherFilters_andNeverShowsASuspendedListing() {
        String organizationId = "6f1c2a5e-0000-4000-8000-000000000001";
        jdbcTemplate.update("UPDATE listings SET seller_organization_id = ? WHERE listing_id IN ('r-1', 'a-2')",
                organizationId);
        ListingSearchFilter all = new ListingSearchFilter(null, null, null, null, null, null, null, false, null,
                organizationId, null);
        ListingSearchFilter arabica = new ListingSearchFilter(null, null, CoffeeType.ARABICA, null, null, null, null,
                false, null, organizationId, null);

        assertThat(ids(all)).containsExactly("a-2", "r-1");
        assertThat(ids(arabica)).containsExactly("a-2");
        assertThat(search.execute(new ListingSearchQuery(PAGE, null, null, arabica)).facets().coffeeTypes())
                .containsExactly(new ListingFacets.Count<>(CoffeeType.ARABICA, 1));

        moderate.execute("operator-1", "a-2", "k-1", ListingModerationAction.SUSPEND, "Sai anh");

        assertThat(ids(all)).containsExactly("r-1");
        assertThat(ids(arabica)).isEmpty();
    }

    @Test
    void facets_overTheWholeSearch_beforePaging() {
        ListingSearchResult result = search.execute(new ListingSearchQuery(PageQuery.of(0, 1), null, null,
                ListingSearchFilter.NONE));

        ListingFacets facets = result.facets();
        assertThat(facets.coffeeTypes()).containsExactly(new ListingFacets.Count<>(CoffeeType.ROBUSTA, 2),
                new ListingFacets.Count<>(CoffeeType.ARABICA, 1));
        assertThat(facets.provinces()).containsExactlyInAnyOrder(new ListingFacets.Count<>(Province.DAK_LAK, 1),
                new ListingFacets.Count<>(Province.LAM_DONG, 1), new ListingFacets.Count<>(Province.GIA_LAI, 1));
        assertThat(facets.minPrice()).isEqualByComparingTo("52000.00");
        assertThat(facets.maxPrice()).isEqualByComparingTo("98000.50");

        ListingFacets none = search.execute(new ListingSearchQuery(PAGE, null, null,
                filter("khong co", null, null, null, null, null, null, false, null, null))).facets();
        assertThat(none.provinces()).isEmpty();
        assertThat(none.coffeeTypes()).isEmpty();
        assertThat(none.minPrice()).isNull();
        assertThat(none.maxPrice()).isNull();
    }

    @Test
    void createdAt_andTheProductsCurrentImages() {
        ListingResponse listing = getListing.execute("r-1");

        assertThat(listing.createdAt()).isEqualTo(Instant.parse("2026-12-01T01:00:00Z"));
        assertThat(listing.imageUrls()).containsExactly("https://cdn.test/1.jpg", "https://cdn.test/2.jpg");

        jdbcTemplate.update("DELETE FROM products");
        assertThat(getListing.execute("r-1").imageUrls()).isNull();
    }
}
