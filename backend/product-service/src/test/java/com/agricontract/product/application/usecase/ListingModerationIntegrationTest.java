package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.CoffeeQualitySpecDto;
import com.agricontract.product.application.dto.CreateListingRequest;
import com.agricontract.product.application.dto.ListingResponse;
import com.agricontract.product.application.dto.ListingSearchQuery;
import com.agricontract.product.application.dto.PagedResult;
import com.agricontract.product.application.dto.ReleaseListingReservationRequest;
import com.agricontract.product.application.dto.ReputationLookup;
import com.agricontract.product.application.dto.ListingCaller;
import com.agricontract.product.application.dto.ReserveListingQuantityRequest;
import com.agricontract.product.application.dto.SellerListingPage;
import com.agricontract.product.application.dto.StaffListingRow;
import com.agricontract.product.application.dto.UserEligibility;
import com.agricontract.product.application.port.SellerReputationPort;
import com.agricontract.product.application.port.UserContactPort;
import com.agricontract.product.application.port.SellerOrganizationPort;
import com.agricontract.product.application.port.UserEligibilityPort;
import com.agricontract.product.common.exception.EmailNotVerifiedException;
import com.agricontract.product.common.exception.IdempotencyKeyReusedException;
import com.agricontract.product.common.exception.ListingNotFoundException;
import com.agricontract.product.common.exception.NotListingSellerException;
import com.agricontract.product.common.exception.OfferedQuantityBelowReservedException;
import com.agricontract.product.common.exception.PlotNotEligibleException;
import com.agricontract.product.common.exception.PlotNotOwnedException;
import com.agricontract.product.common.exception.ReservationConflictException;
import com.agricontract.product.common.exception.UserServiceUnavailableException;
import com.agricontract.product.domain.model.Listing;
import com.agricontract.product.domain.model.vo.*;
import com.agricontract.product.domain.model.vo.ListingModerationAction;
import com.agricontract.product.domain.model.vo.ListingStatus;
import com.agricontract.product.domain.repository.ListingRepository;
import com.agricontract.product.domain.repository.PageQuery;
import com.agricontract.product.domain.repository.ReservationRepository;
import com.agricontract.product.domain.repository.SellerListingFilter;
import com.agricontract.product.domain.repository.StaffListingFilter;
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
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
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
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;

/**
 * suspendListing, unsuspendListing and searchListingsForStaff on real MySQL (D158, #901): what a suspension hides
 * and blocks, idempotency, the outbox command and the 503 when the seller's email cannot be read.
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
        GetSellerListingsUseCaseImpl.class, ListingModerationRepositoryImpl.class,
        OutboxListingModerationNotifier.class, ModerateListingUseCaseImpl.class,
        SearchListingsForStaffUseCaseImpl.class, GetListingUseCaseImpl.class, ListActiveListingsUseCaseImpl.class,
        ListingSearchItems.class, SavedListingRepositoryImpl.class, ListSavedListingsUseCaseImpl.class,
        SaveListingUseCaseImpl.class, ListingModerationIntegrationTest.Json.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers(disabledWithoutDocker = true)
class ListingModerationIntegrationTest {

    @Container
    @ServiceConnection
    static MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.0");

    @TestConfiguration
    static class Json {
        @Bean
        ObjectMapper objectMapper() {
            return new ObjectMapper().findAndRegisterModules().disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        }
    }

    private static final String SELLER = "seller-1";
    private static final String OPERATOR = "operator-1";
    private static final ListingId LISTING_ID = new ListingId("listing-1");
    private static final ListingId OTHER_ID = new ListingId("listing-2");
    private static final ListingCaller BUYER = new ListingCaller("buyer-1", List.of("ROLE_BUYER"));
    private static final PageQuery PAGE = PageQuery.of(0, 20);

    @Autowired private ModerateListingUseCase moderate;
    @Autowired private SearchListingsForStaffUseCase staffSearch;
    @Autowired private GetListingUseCase getListing;
    @Autowired private ListActiveListingsUseCase search;
    @Autowired private ListSavedListingsUseCase savedListings;
    @Autowired private SaveListingUseCase save;
    @Autowired private CloseListingUseCase closeUseCase;
    @Autowired private ReopenListingUseCase reopenUseCase;
    @Autowired private UpdateListingUseCase updateUseCase;
    @Autowired private ReserveListingQuantityUseCase reserveUseCase;
    @Autowired private ListingRepository listingRepository;
    @Autowired private JdbcTemplate jdbcTemplate;
    @MockBean private UserEligibilityPort userEligibilityPort;
    @MockBean private SellerOrganizationPort organizationPort;
    @MockBean private UserContactPort userContactPort;
    @MockBean private SellerReputationPort sellerReputationPort;

    private final AtomicInteger keys = new AtomicInteger();

    @BeforeEach
    void setUp() {
        jdbcTemplate.update("DELETE FROM product_domain_events");
        PlotFixtures.deletePlotsAndListings(jdbcTemplate);
        PlotFixtures.insertRegistryEntry(jdbcTemplate, PlotFixtures.PLOT_ID, SELLER);
        listing(LISTING_ID, "Ca phe Robusta");
        listing(OTHER_ID, "Ca phe Arabica");
        when(userEligibilityPort.load(anyString())).thenAnswer(inv -> Optional.of(
                new UserEligibility(inv.getArgument(0), "VERIFIED", null, null)));
        when(userContactPort.getEmail(SELLER)).thenReturn("seller@example.com");
        when(sellerReputationPort.lookup(any())).thenReturn(new ReputationLookup(Map.of(), true));
    }

    private void listing(ListingId id, String productName) {
        listingRepository.save(Listing.create(id, SELLER, new ProductId("product-1"), productName,
                "https://cdn.test/cover.jpg", new BigDecimal("50000"), new BigDecimal("1000"),
                new BigDecimal("50000.00"), PlotFixtures.onePlot(), GoodsFixtures.coffeeGoods()));
    }

    private String key() {
        return "key-" + keys.incrementAndGet();
    }

    private void suspend(String key) {
        moderate.execute(OPERATOR, LISTING_ID.value(), key, ListingModerationAction.SUSPEND, "Anh sai san pham");
    }

    @Autowired private ObjectMapper objectMapper;

    private List<JsonNode> mailCommands() {
        return jdbcTemplate.queryForList("SELECT CAST(payload AS CHAR) FROM product_domain_events "
                        + "WHERE event_type = 'notification.listing_moderation_requested' ORDER BY id", String.class)
                .stream().map(json -> {
                    try {
                        return objectMapper.readTree(json);
                    } catch (Exception e) {
                        throw new IllegalStateException(e);
                    }
                }).toList();
    }

    private List<String> searchIds(ListingCaller viewer) {
        return search.execute(new ListingSearchQuery(PAGE, null, viewer)).page().content().stream()
                .map(item -> item.listing().listingId()).toList();
    }

    @Test
    void suspend_hidesTheListing_fromBuyers_butNotFromItsSellerOrOperator() {
        String tokenBefore = listingRepository.findById(LISTING_ID).orElseThrow().getVersionToken();
        save.execute("buyer-1", LISTING_ID.value(), key());

        suspend(key());

        assertThat(searchIds(BUYER)).containsExactly(OTHER_ID.value());
        assertThat(searchIds(null)).containsExactly(OTHER_ID.value());
        assertThat(savedListings.execute(BUYER, PAGE).page().content()).isEmpty();
        assertThatThrownBy(() -> getListing.execute(LISTING_ID.value(), BUYER))
                .isInstanceOf(ListingNotFoundException.class);
        assertThatThrownBy(() -> getListing.execute(LISTING_ID.value(), null))
                .isInstanceOf(ListingNotFoundException.class);
        ListingResponse asSeller = getListing.execute(LISTING_ID.value(),
                new ListingCaller(SELLER, List.of("ROLE_SELLER")));
        assertThat(asSeller.suspended()).isTrue();
        assertThat(asSeller.suspendedReason()).isEqualTo("Anh sai san pham");
        assertThat(getListing.execute(LISTING_ID.value(), new ListingCaller(OPERATOR, List.of("ROLE_OPERATOR")))
                .suspended()).isTrue();
        // status, inventory and the version token stay
        Listing stored = listingRepository.findById(LISTING_ID).orElseThrow();
        assertThat(stored.getStatus()).isEqualTo(ListingStatus.AVAILABLE);
        assertThat(stored.getVersionToken()).isEqualTo(tokenBefore);
        // a listing that is not suspended shows suspended false to its seller and nothing to a buyer
        assertThat(getListing.execute(OTHER_ID.value(), new ListingCaller(SELLER, List.of("ROLE_SELLER"))).suspended())
                .isFalse();
        assertThat(getListing.execute(OTHER_ID.value(), BUYER).suspended()).isNull();
    }

    @Test
    void suspended_blocksReserve_andTheSellersUpdateCloseAndReopen() {
        String token = listingRepository.findById(LISTING_ID).orElseThrow().getVersionToken();
        suspend(key());

        assertThatThrownBy(() -> reserveUseCase.execute(new ReserveListingQuantityRequest("contract-1",
                LISTING_ID.value(), new BigDecimal("1000"), token)))
                .isInstanceOfSatisfying(ReservationConflictException.class, e ->
                        assertThat(e.getCode()).isEqualTo(ReservationConflictException.LISTING_STATE_CONFLICT));
        assertThatThrownBy(() -> closeUseCase.execute(SELLER, LISTING_ID.value(), key()))
                .isInstanceOf(ReservationConflictException.class);
        assertThatThrownBy(() -> reopenUseCase.execute(SELLER, LISTING_ID.value(), key()))
                .isInstanceOf(ReservationConflictException.class);
        assertThatThrownBy(() -> updateUseCase.execute(SELLER, LISTING_ID.value(), key(), new CreateListingRequest(
                "product-1", "Ca phe Robusta", "KG", new BigDecimal("60000"), new BigDecimal("1000"), "52000.00",
                List.of(PlotFixtures.PLOT_ID), "Buon Ma Thuot, Dak Lak",
                new CoffeeQualitySpecDto(Commodity.COFFEE, CoffeeType.ROBUSTA, new BigDecimal("12.5"),
                        new BigDecimal("0.5"), new BigDecimal("5.0")),
                "Bao day 60 kg", "Kho HTX Ea Kar", LocalDate.of(2026, 12, 1), null)))
                .isInstanceOfSatisfying(ReservationConflictException.class, e ->
                        assertThat(e.getCode()).isEqualTo(ReservationConflictException.LISTING_STATE_CONFLICT));
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM listing_reservations", Long.class)).isZero();
        assertThat(listingRepository.findById(LISTING_ID).orElseThrow().getStatus())
                .isEqualTo(ListingStatus.AVAILABLE);
    }

    @Test
    void sameKey_isANoOp_aNewKey_isAStateConflict_andUnsuspendRestoresIt() {
        suspend("k-1");
        suspend("k-1");
        assertThatThrownBy(() -> suspend("k-2")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> moderate.execute(OPERATOR, OTHER_ID.value(), "k-1",
                ListingModerationAction.SUSPEND, "Anh sai san pham"))
                .isInstanceOf(IdempotencyKeyReusedException.class);

        moderate.execute(OPERATOR, LISTING_ID.value(), "k-3", ListingModerationAction.UNSUSPEND, "Da sua anh");

        assertThat(listingRepository.findById(LISTING_ID).orElseThrow().isSuspended()).isFalse();
        assertThat(searchIds(BUYER)).containsExactlyInAnyOrder(LISTING_ID.value(), OTHER_ID.value());
        assertThatThrownBy(() -> moderate.execute(OPERATOR, LISTING_ID.value(), "k-4",
                ListingModerationAction.UNSUSPEND, "Lan nua")).isInstanceOf(IllegalStateException.class);

        assertThat(jdbcTemplate.queryForList(
                "SELECT action FROM listing_moderation_events ORDER BY id", String.class))
                .containsExactly("SUSPEND", "UNSUSPEND");
        List<JsonNode> mails = mailCommands();
        assertThat(mails).hasSize(2);
        JsonNode suspended = mails.get(0);
        assertThat(suspended.get("eventType").asText()).isEqualTo("notification.listing_moderation_requested");
        assertThat(suspended.get("producer").asText()).isEqualTo("product-service");
        assertThat(suspended.get("aggregateId").asText()).isEqualTo("listing-1");
        JsonNode payload = suspended.get("payload");
        assertThat(payload.fieldNames()).toIterable().containsExactlyInAnyOrder("listingId", "productName", "userId",
                "recipientEmail", "action", "reason", "occurredAt");
        assertThat(payload.get("listingId").asText()).isEqualTo("listing-1");
        assertThat(payload.get("productName").asText()).isEqualTo("Ca phe Robusta");
        assertThat(payload.get("userId").asText()).isEqualTo("seller-1");
        assertThat(payload.get("recipientEmail").asText()).isEqualTo("seller@example.com");
        assertThat(payload.get("action").asText()).isEqualTo("SUSPENDED");
        assertThat(payload.get("reason").asText()).isEqualTo("Anh sai san pham");
        assertThat(mails.get(1).get("payload").get("action").asText()).isEqualTo("UNSUSPENDED");
        assertThat(mails.get(1).get("payload").get("reason").asText()).isEqualTo("Da sua anh");
    }

    @Test
    void sellerEmailUnreadable_changesNothing() {
        doThrow(new UserServiceUnavailableException("down", null)).when(userContactPort).getEmail(SELLER);

        assertThatThrownBy(() -> suspend(key())).isInstanceOf(UserServiceUnavailableException.class);

        assertThat(listingRepository.findById(LISTING_ID).orElseThrow().isSuspended()).isFalse();
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM listing_moderation_events", Long.class))
                .isZero();
        assertThat(mailCommands()).isEmpty();
        assertThatThrownBy(() -> moderate.execute(OPERATOR, "missing", key(), ListingModerationAction.SUSPEND,
                "x")).isInstanceOf(ListingNotFoundException.class);
    }

    @Test
    void sellerEmailNotVerified_isUnavailableToTheOperator_andChangesNothing() {
        doThrow(new EmailNotVerifiedException()).when(userContactPort).getEmail(SELLER);

        assertThatThrownBy(() -> suspend(key())).isInstanceOf(UserServiceUnavailableException.class);

        assertThat(listingRepository.findById(LISTING_ID).orElseThrow().isSuspended()).isFalse();
        assertThat(mailCommands()).isEmpty();
    }

    @Test
    void staffSearch_anyStatus_newestFirst_filters() {
        listing(new ListingId("listing-3"), "Ho tieu 100%");
        // listings.created_at keeps whole seconds (V1): set distinct times
        for (int i = 1; i <= 3; i++) {
            jdbcTemplate.update("UPDATE listings SET created_at = ? WHERE listing_id = ?",
                    "2026-12-01 0" + i + ":00:00", "listing-" + i);
        }
        jdbcTemplate.update("UPDATE listings SET seller_organization_id = '6f1c2a5e-0000-4000-8000-000000000001', "
                + "seller_org_name = 'HTX Ea Tu' WHERE listing_id = 'listing-1'");
        closeUseCase.execute(SELLER, OTHER_ID.value(), key());
        suspend(key());

        PagedResult<StaffListingRow> all = staffSearch.execute(new StaffListingFilter(null, null, null), PAGE);
        assertThat(all.content()).extracting(StaffListingRow::listingId)
                .containsExactly("listing-3", "listing-2", "listing-1");
        assertThat(all.content().get(2).suspended()).isTrue();
        assertThat(all.content()).extracting(StaffListingRow::sellerOrgName).containsExactly(null, null, "HTX Ea Tu");
        assertThat(all.content().get(0).createdAt()).isNotNull();

        assertThat(staffSearch.execute(new StaffListingFilter(null, null, true), PAGE).content())
                .extracting(StaffListingRow::listingId).containsExactly("listing-1");
        assertThat(staffSearch.execute(new StaffListingFilter(null, ListingStatus.CLOSED, false), PAGE).content())
                .extracting(StaffListingRow::listingId).containsExactly("listing-2");
        assertThat(staffSearch.execute(new StaffListingFilter("ARABICA", null, null), PAGE).content())
                .extracting(StaffListingRow::listingId).containsExactly("listing-2");
        assertThat(staffSearch.execute(new StaffListingFilter("100%", null, null), PAGE).content())
                .extracting(StaffListingRow::listingId).containsExactly("listing-3");
        assertThat(staffSearch.execute(new StaffListingFilter("seller-1", null, null), PAGE).totalElements())
                .isEqualTo(3);
        assertThat(staffSearch.execute(new StaffListingFilter("listing-1", null, null), PAGE).content())
                .extracting(StaffListingRow::listingId).containsExactly("listing-1");
    }
}
