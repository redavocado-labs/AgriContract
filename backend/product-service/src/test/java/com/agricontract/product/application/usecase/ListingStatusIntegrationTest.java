package com.agricontract.product.application.usecase;

import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.ParameterizedTest;
import com.agricontract.product.common.exception.ActorNotEligibleException;
import com.agricontract.product.application.dto.CoffeeQualitySpecDto;
import com.agricontract.product.application.dto.CreateListingRequest;
import com.agricontract.product.application.dto.ListingResponse;
import com.agricontract.product.application.dto.ReleaseListingReservationRequest;
import com.agricontract.product.application.dto.ReserveListingQuantityRequest;
import com.agricontract.product.application.dto.SellerListingPage;
import com.agricontract.product.application.dto.UserEligibility;
import com.agricontract.product.application.port.SellerOrganizationPort;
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
import com.agricontract.product.domain.model.vo.ListingStatus;
import com.agricontract.product.domain.repository.ListingRepository;
import com.agricontract.product.domain.repository.PageQuery;
import com.agricontract.product.domain.repository.ReservationRepository;
import com.agricontract.product.domain.repository.SellerListingFilter;
import com.agricontract.product.infrastructure.config.ClockConfig;
import com.agricontract.product.infrastructure.messaging.OutboxListingChangePublisher;
import com.agricontract.product.infrastructure.persistence.SpringTransactionRunner;
import com.agricontract.product.infrastructure.persistence.mapper.ListingMapperImpl;
import com.agricontract.product.infrastructure.persistence.mapper.PlotRegistryMapperImpl;
import com.agricontract.product.infrastructure.persistence.mapper.ProductMapper;
import com.agricontract.product.infrastructure.persistence.mapper.ReservationMapperImpl;
import com.agricontract.product.infrastructure.persistence.repository.ListingEditKeyRepositoryImpl;
import com.agricontract.product.infrastructure.persistence.repository.ListingRepositoryImpl;
import com.agricontract.product.infrastructure.persistence.repository.PlotRegistryRepositoryImpl;
import com.agricontract.product.infrastructure.persistence.repository.PlotReviewRepositoryImpl;
import com.agricontract.product.infrastructure.persistence.repository.ProductRepositoryImpl;
import com.agricontract.product.infrastructure.persistence.repository.ReservationRepositoryImpl;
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
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;

/**
 * closeListing, reopenListing and listSellerListings on real MySQL (#901): status, close reason, reservations that a
 * close leaves alone, the reopen rule of §8b.1 / D48, Idempotency-Key replay, filters and counts.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({OutboxListingChangePublisher.class, ListingRepositoryImpl.class,
        ReservationRepositoryImpl.class, PlotRegistryRepositoryImpl.class,
        ListingEditKeyRepositoryImpl.class, ListingMapperImpl.class, ReservationMapperImpl.class,
        PlotRegistryMapperImpl.class, SpringTransactionRunner.class, ClockConfig.class,
        UpdateListingUseCaseImpl.class, ListingPlotPicker.class, SellerTradingGate.class,
        ReserveListingQuantityUseCaseImpl.class, ReleaseListingReservationUseCaseImpl.class,
        ReservationReleaser.class, ListingViews.class, ProductRepositoryImpl.class, ProductMapper.class,
        JacksonAutoConfiguration.class, PlotReviewRepositoryImpl.class,
        ListingStatusChanges.class, CloseListingUseCaseImpl.class, ReopenListingUseCaseImpl.class,
        GetSellerListingsUseCaseImpl.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers(disabledWithoutDocker = true)
class ListingStatusIntegrationTest {

    @Container
    @ServiceConnection
    static MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.0");

    private static final String SELLER = "seller-1";
    private static final ListingId LISTING_ID = new ListingId("listing-1");

    @Autowired private CloseListingUseCase closeUseCase;
    @Autowired private ReopenListingUseCase reopenUseCase;
    @Autowired private GetSellerListingsUseCase sellerListings;
    @Autowired private ReserveListingQuantityUseCase reserveUseCase;
    @Autowired private ReleaseListingReservationUseCase releaseUseCase;
    @Autowired private UpdateListingUseCase updateUseCase;
    @Autowired private ListingRepository listingRepository;
    @Autowired private JdbcTemplate jdbcTemplate;
    @MockBean private UserEligibilityPort userEligibilityPort;
    @MockBean private SellerOrganizationPort organizationPort;

    private final AtomicInteger keys = new AtomicInteger();

    @BeforeEach
    void setUp() {
        jdbcTemplate.update("DELETE FROM product_domain_events");
        PlotFixtures.deletePlotsAndListings(jdbcTemplate);
        PlotFixtures.insertRegistryEntry(jdbcTemplate, PlotFixtures.PLOT_ID, SELLER);
        listing(LISTING_ID, "Ca phe Robusta");
        when(userEligibilityPort.load(anyString())).thenAnswer(inv -> Optional.of(
                new UserEligibility(inv.getArgument(0), "VERIFIED", null, null)));
    }

    private void listing(ListingId id, String productName) {
        listingRepository.save(Listing.create(id, SELLER, new ProductId("product-1"), productName,
                "https://cdn.test/cover.jpg", new BigDecimal("50000"), new BigDecimal("1000"),
                new BigDecimal("50000.00"), PlotFixtures.onePlot(), GoodsFixtures.coffeeGoods()));
    }

    private String key() {
        return "key-" + keys.incrementAndGet();
    }

    private void reserve(String contractId, String quantity) {
        reserveUseCase.execute(new ReserveListingQuantityRequest(contractId, LISTING_ID.value(),
                new BigDecimal(quantity), listingRepository.findById(LISTING_ID).orElseThrow().getVersionToken()));
    }

    private void release(String contractId, String quantity) {
        releaseUseCase.execute(contractId, new ReleaseListingReservationRequest(LISTING_ID.value(),
                new BigDecimal(quantity), "CREATE_PERSISTENCE_COMPENSATION"));
    }

    private Map<String, Object> row() {
        return jdbcTemplate.queryForMap("SELECT quantity_available, status, close_reason FROM listings "
                + "WHERE listing_id = ?", LISTING_ID.value());
    }

    @Test
    void close_keepsReservations_refusesNewOnes_andAReleaseDoesNotReopenIt() {
        reserve("contract-1", "1000");
        String token = listingRepository.findById(LISTING_ID).orElseThrow().getVersionToken();

        closeUseCase.execute(SELLER, LISTING_ID.value(), key());

        assertThat(row()).containsEntry("status", "CLOSED").containsEntry("close_reason", "SELLER_CLOSED");
        assertThat(((BigDecimal) row().get("quantity_available"))).isEqualByComparingTo("49000");
        // a seller change moves the version token on
        assertThat(listingRepository.findById(LISTING_ID).orElseThrow().getVersionToken()).isNotEqualTo(token);
        assertThatThrownBy(() -> reserve("contract-2", "1000")).isInstanceOf(ReservationConflictException.class);

        release("contract-1", "1000");
        assertThat(row()).containsEntry("status", "CLOSED").containsEntry("close_reason", "SELLER_CLOSED");
        assertThat(((BigDecimal) row().get("quantity_available"))).isEqualByComparingTo("50000");
    }

    @Test
    void close_isIdempotent_byKeyAndByState() {
        String first = key();
        closeUseCase.execute(SELLER, LISTING_ID.value(), first);
        closeUseCase.execute(SELLER, LISTING_ID.value(), first);
        // another key on an already seller-closed listing: still 204, nothing changes
        closeUseCase.execute(SELLER, LISTING_ID.value(), key());

        assertThat(row()).containsEntry("status", "CLOSED").containsEntry("close_reason", "SELLER_CLOSED");
        // the close key used for a reopen, or for another listing, is 409
        assertThatThrownBy(() -> reopenUseCase.execute(SELLER, LISTING_ID.value(), first))
                .isInstanceOf(IdempotencyKeyReusedException.class);
    }

    @Test
    void reopen_recomputesTheStatus_asAnEditDoes() {
        reserve("contract-1", "1000");
        closeUseCase.execute(SELLER, LISTING_ID.value(), key());

        String reopenKey = key();
        reopenUseCase.execute(SELLER, LISTING_ID.value(), reopenKey);
        assertThat(row()).containsEntry("status", "PARTIALLY_COMMITTED").containsEntry("close_reason", null);
        // a repeat of the same key answers again without a 409
        reopenUseCase.execute(SELLER, LISTING_ID.value(), reopenKey);

        release("contract-1", "1000");
        closeUseCase.execute(SELLER, LISTING_ID.value(), key());
        reopenUseCase.execute(SELLER, LISTING_ID.value(), key());
        assertThat(row()).containsEntry("status", "AVAILABLE");
    }

    @Test
    void reopen_notSellerClosed_orNothingLeft_is409() {
        assertThatThrownBy(() -> reopenUseCase.execute(SELLER, LISTING_ID.value(), key()))
                .isInstanceOf(ReservationConflictException.class)
                .extracting("code").isEqualTo(ReservationConflictException.LISTING_STATE_CONFLICT);

        // the last stock reserved: INVENTORY_EXHAUSTED, not a seller close
        reserve("contract-1", "50000");
        assertThat(row()).containsEntry("close_reason", "INVENTORY_EXHAUSTED");
        assertThatThrownBy(() -> reopenUseCase.execute(SELLER, LISTING_ID.value(), key()))
                .isInstanceOf(ReservationConflictException.class);

        // seller-closed with nothing available
        closeUseCase.execute(SELLER, LISTING_ID.value(), key());
        assertThat(row()).containsEntry("close_reason", "SELLER_CLOSED");
        assertThatThrownBy(() -> reopenUseCase.execute(SELLER, LISTING_ID.value(), key()))
                .isInstanceOf(ReservationConflictException.class)
                .extracting("code").isEqualTo(ReservationConflictException.LISTING_STATE_CONFLICT);
    }

    private void memberOf(boolean suspended, String organizationStatus, String... permissions) {
        when(organizationPort.membershipOf(SELLER)).thenReturn(Optional.of(new SellerOrganizationPort.SellerMembership(
                new SellerOrganization("6f1c2a5e-0000-4000-8000-000000000001", "HTX Ea Tu"), suspended,
                organizationStatus, Set.of(permissions))));
    }

    // D132 (#836): a suspended member, one of an organization that is not VERIFIED, or one without TRADE can stop
    // selling, not start
    @ParameterizedTest
    @CsvSource({"true, VERIFIED, TRADE", "false, SUSPENDED, TRADE", "false, VERIFIED, ''", "false, VERIFIED, SIGN"})
    void reopen_byAMemberWhoMayNotTrade_is403_andChangesNothing_closeStaysAllowed(boolean suspended,
                                                                                  String organizationStatus,
                                                                                  String permission) {
        memberOf(suspended, organizationStatus, permission.isEmpty() ? new String[0] : new String[]{permission});
        closeUseCase.execute(SELLER, LISTING_ID.value(), key());
        String token = listingRepository.findById(LISTING_ID).orElseThrow().getVersionToken();
        String reopenKey = key();

        assertThatThrownBy(() -> reopenUseCase.execute(SELLER, LISTING_ID.value(), reopenKey))
                .isInstanceOf(ActorNotEligibleException.class);

        assertThat(row()).containsEntry("status", "CLOSED").containsEntry("close_reason", "SELLER_CLOSED");
        assertThat(listingRepository.findById(LISTING_ID).orElseThrow().getVersionToken()).isEqualTo(token);
        // the refused request did not use up its key
        memberOf(false, "VERIFIED", "TRADE");
        reopenUseCase.execute(SELLER, LISTING_ID.value(), reopenKey);
        assertThat(row()).containsEntry("status", "AVAILABLE");
    }

    @Test
    void anotherSeller_is403_unknownListing_is404() {
        assertThatThrownBy(() -> closeUseCase.execute("seller-2", LISTING_ID.value(), key()))
                .isInstanceOf(NotListingSellerException.class);
        assertThatThrownBy(() -> reopenUseCase.execute("seller-2", LISTING_ID.value(), key()))
                .isInstanceOf(NotListingSellerException.class);
        assertThatThrownBy(() -> closeUseCase.execute(SELLER, "missing", key()))
                .isInstanceOf(ListingNotFoundException.class);
        assertThat(row()).containsEntry("status", "AVAILABLE");
    }

    @Test
    void sellerListings_filtersSortStatusCountsAndReservedOffers() {
        listing(new ListingId("listing-2"), "Ca phe Arabica");
        listing(new ListingId("listing-3"), "Tieu_den 100%");
        reserve("contract-1", "1000");
        reserve("contract-2", "1000");
        closeUseCase.execute(SELLER, "listing-2", key());
        PageQuery page = PageQuery.of(0, 20);

        SellerListingPage all = sellerListings.execute(SELLER, new SellerListingFilter(null, null, false), page);
        assertThat(all.content()).extracting(l -> l.listingId())
                .containsExactly("listing-3", "listing-2", "listing-1");
        assertThat(all.content()).extracting(l -> l.reservedOffers()).containsExactly(0, 0, 2);
        assertThat(all.statusCounts()).containsEntry(ListingStatus.PARTIALLY_COMMITTED, 1L)
                .containsEntry(ListingStatus.CLOSED, 1L).containsEntry(ListingStatus.AVAILABLE, 1L);

        assertThat(sellerListings.execute(SELLER, new SellerListingFilter(null, null, true), page).content())
                .extracting(l -> l.listingId()).containsExactly("listing-1", "listing-2", "listing-3");

        SellerListingPage closed = sellerListings.execute(SELLER,
                new SellerListingFilter(null, ListingStatus.CLOSED, false), page);
        assertThat(closed.content()).extracting(l -> l.listingId()).containsExactly("listing-2");
        assertThat(closed.totalElements()).isEqualTo(1);
        // the counts ignore the status filter, so every tab shows its own
        assertThat(closed.statusCounts()).hasSize(3);

        SellerListingPage coffee = sellerListings.execute(SELLER, new SellerListingFilter("CA PHE", null, false), page);
        assertThat(coffee.totalElements()).isEqualTo(2);
        assertThat(coffee.statusCounts()).doesNotContainKey(ListingStatus.AVAILABLE);
        assertThat(sellerListings.execute(SELLER, new SellerListingFilter("_den 100%", null, false), page)
                .content()).extracting(l -> l.listingId()).containsExactly("listing-3");
        assertThat(sellerListings.execute(SELLER, new SellerListingFilter("%", null, false), page)
                .totalElements()).isEqualTo(1);
        assertThat(sellerListings.execute("seller-2", new SellerListingFilter(null, null, false), page)
                .totalElements()).isZero();
    }
}
