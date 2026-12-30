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

/**
 * saveListing, unsaveListing, listSavedListings and the {@code saved} flag on real MySQL (#901, answer Q2: per buyer
 * account).
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({OutboxListingChangePublisher.class, ListingRepositoryImpl.class,
        ReservationRepositoryImpl.class, PlotRegistryRepositoryImpl.class,
        ListingEditKeyRepositoryImpl.class, ListingMapperImpl.class, ReservationMapperImpl.class,
        PlotRegistryMapperImpl.class, SpringTransactionRunner.class, ClockConfig.class, ListingViews.class, ProductRepositoryImpl.class, ProductMapper.class,
        JacksonAutoConfiguration.class,
        PlotReviewRepositoryImpl.class, SavedListingRepositoryImpl.class, ListingSearchItems.class,
        SaveListingUseCaseImpl.class, UnsaveListingUseCaseImpl.class, ListSavedListingsUseCaseImpl.class,
        GetListingUseCaseImpl.class, ListActiveListingsUseCaseImpl.class, ListingStatusChanges.class,
        CloseListingUseCaseImpl.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers(disabledWithoutDocker = true)
class SavedListingIntegrationTest {

    @Container
    @ServiceConnection
    static MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.0");

    private static final String SELLER = "seller-1";
    private static final ListingCaller BUYER = new ListingCaller("buyer-1", List.of("ROLE_BUYER"));
    private static final ListingCaller OTHER_BUYER = new ListingCaller("buyer-2", List.of("ROLE_BUYER"));
    private static final PageQuery PAGE = PageQuery.of(0, 20);

    @Autowired private SaveListingUseCase save;
    @Autowired private UnsaveListingUseCase unsave;
    @Autowired private ListSavedListingsUseCase savedListings;
    @Autowired private GetListingUseCase getListing;
    @Autowired private ListActiveListingsUseCase search;
    @Autowired private CloseListingUseCase close;
    @Autowired private ListingRepository listingRepository;
    @Autowired private JdbcTemplate jdbcTemplate;
    @MockBean private SellerReputationPort sellerReputationPort;

    private final AtomicInteger keys = new AtomicInteger();

    @BeforeEach
    void setUp() {
        jdbcTemplate.update("DELETE FROM product_domain_events");
        jdbcTemplate.update("DELETE FROM saved_listings");
        PlotFixtures.deletePlotsAndListings(jdbcTemplate);
        PlotFixtures.insertRegistryEntry(jdbcTemplate, PlotFixtures.PLOT_ID, SELLER);
        for (String id : new String[]{"listing-1", "listing-2", "listing-3"}) {
            listingRepository.save(Listing.create(new ListingId(id), SELLER, new ProductId("product-1"),
                    "Ca phe Robusta", "https://cdn.test/cover.jpg", new BigDecimal("50000"), new BigDecimal("1000"),
                    new BigDecimal("50000.00"), PlotFixtures.onePlot(), GoodsFixtures.coffeeGoods()));
        }
        when(sellerReputationPort.lookup(any())).thenReturn(new ReputationLookup(Map.of(), true));
    }

    private String key() {
        return "key-" + keys.incrementAndGet();
    }

    private List<String> savedIds(ListingCaller buyer) {
        return savedListings.execute(buyer, PAGE).page().content().stream()
                .map(item -> item.listing().listingId()).toList();
    }

    @Test
    void save_isIdempotent_perBuyerAccount_newestSaveFirst() throws Exception {
        save.execute("buyer-1", "listing-1", key());
        Thread.sleep(2);
        save.execute("buyer-1", "listing-3", key());
        save.execute("buyer-1", "listing-1", key());
        save.execute("buyer-2", "listing-2", key());

        assertThat(savedIds(BUYER)).containsExactly("listing-3", "listing-1");
        assertThat(savedListings.execute(BUYER, PAGE).page().totalElements()).isEqualTo(2);
        assertThat(savedListings.execute(BUYER, PAGE).page().content())
                .allSatisfy(item -> assertThat(item.listing().saved()).isTrue());
        assertThat(savedIds(OTHER_BUYER)).containsExactly("listing-2");
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM saved_listings", Long.class)).isEqualTo(3);
    }

    @Test
    void unsave_isIdempotent_andUnknownListing_is404() {
        save.execute("buyer-1", "listing-1", key());

        unsave.execute("buyer-1", "listing-1", key());
        unsave.execute("buyer-1", "listing-1", key());
        unsave.execute("buyer-1", "listing-2", key());

        assertThat(savedIds(BUYER)).isEmpty();
        assertThatThrownBy(() -> save.execute("buyer-1", "missing", key()))
                .isInstanceOf(ListingNotFoundException.class);
        assertThatThrownBy(() -> unsave.execute("buyer-1", "missing", key()))
                .isInstanceOf(ListingNotFoundException.class);
    }

    @Test
    void save_aSuspendedListing_is404_andWritesNoRow() {
        jdbcTemplate.update("UPDATE listings SET suspended_at = UTC_TIMESTAMP(6), suspended_reason = 'Anh sai san pham', "
                + "suspended_by = 'operator-1' WHERE listing_id = 'listing-1'");

        assertThatThrownBy(() -> save.execute("buyer-1", "listing-1", key()))
                .isInstanceOf(ListingNotFoundException.class);
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM saved_listings WHERE listing_id = 'listing-1'",
                Long.class)).isZero();
    }

    @Test
    void aClosedSavedListing_staysInTheList_withItsStatus() {
        save.execute("buyer-1", "listing-2", key());
        close.execute(SELLER, "listing-2", key());

        ListingSearchResult result = savedListings.execute(BUYER, PAGE);
        assertThat(result.page().content()).singleElement()
                .satisfies(item -> assertThat(item.listing().status()).isEqualTo(ListingStatus.CLOSED));
    }

    @Test
    void savedFlag_forTheBuyerOnly_inGetListingAndSearch() {
        save.execute("buyer-1", "listing-1", key());

        assertThat(getListing.execute("listing-1", BUYER).saved()).isTrue();
        assertThat(getListing.execute("listing-2", BUYER).saved()).isFalse();
        assertThat(getListing.execute("listing-1", OTHER_BUYER).saved()).isFalse();
        assertThat(getListing.execute("listing-1", null).saved()).isNull();
        assertThat(getListing.execute("listing-1", new ListingCaller(SELLER, List.of("ROLE_SELLER"))).saved())
                .isNull();

        assertThat(search.execute(new ListingSearchQuery(PAGE, null, BUYER)).page().content())
                .extracting(item -> item.listing().listingId() + ":" + item.listing().saved())
                .containsExactlyInAnyOrder("listing-1:true", "listing-2:false", "listing-3:false");
    }
}
