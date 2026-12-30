package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.CoffeeQualitySpecDto;
import com.agricontract.product.application.dto.CreateListingRequest;
import com.agricontract.product.application.dto.ReserveListingQuantityRequest;
import com.agricontract.product.application.dto.UserEligibility;
import com.agricontract.product.application.port.SellerOrganizationPort;
import com.agricontract.product.application.port.UserContactPort;
import com.agricontract.product.application.port.UserEligibilityPort;
import com.agricontract.product.domain.model.Category;
import com.agricontract.product.domain.model.Listing;
import com.agricontract.product.domain.model.Product;
import com.agricontract.product.domain.model.vo.CategoryId;
import com.agricontract.product.domain.model.vo.CategoryStatus;
import com.agricontract.product.domain.model.vo.CoffeeQualitySpec;
import com.agricontract.product.domain.model.vo.CoffeeType;
import com.agricontract.product.domain.model.vo.Commodity;
import com.agricontract.product.domain.model.vo.ListingId;
import com.agricontract.product.domain.model.vo.ListingModerationAction;
import com.agricontract.product.domain.model.vo.ProductId;
import com.agricontract.product.domain.repository.CategoryRepository;
import com.agricontract.product.domain.repository.ListingRepository;
import com.agricontract.product.domain.repository.ProductRepository;
import com.agricontract.product.infrastructure.config.ClockConfig;
import com.agricontract.product.infrastructure.contract.FrozenSchemas;
import com.agricontract.product.infrastructure.messaging.OutboxListingChangePublisher;
import com.agricontract.product.infrastructure.messaging.OutboxListingModerationNotifier;
import com.agricontract.product.infrastructure.persistence.SpringTransactionRunner;
import com.agricontract.product.infrastructure.persistence.mapper.ListingMapperImpl;
import com.agricontract.product.infrastructure.persistence.mapper.PlotRegistryMapperImpl;
import com.agricontract.product.infrastructure.persistence.mapper.ReservationMapperImpl;
import com.agricontract.product.infrastructure.persistence.repository.ListingEditKeyRepositoryImpl;
import com.agricontract.product.infrastructure.persistence.repository.ListingModerationRepositoryImpl;
import com.agricontract.product.infrastructure.persistence.repository.ListingRepositoryImpl;
import com.agricontract.product.infrastructure.persistence.repository.PlotRegistryRepositoryImpl;
import com.agricontract.product.infrastructure.persistence.repository.PlotReviewRepositoryImpl;
import com.agricontract.product.infrastructure.persistence.repository.ProductDomainEventJpaRepository;
import com.agricontract.product.infrastructure.persistence.repository.ReservationRepositoryImpl;
import com.agricontract.product.testsupport.GoodsFixtures;
import com.agricontract.product.testsupport.PlotFixtures;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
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
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;

/**
 * listing.changed on real MySQL (#835, design §8d): one event per change in the outbox, in the contract's shape with
 * the version token the change left, none for a repeat, and never a change without its event.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({OutboxListingChangePublisher.class, OutboxListingModerationNotifier.class, ListingRepositoryImpl.class,
        ReservationRepositoryImpl.class, PlotRegistryRepositoryImpl.class, ListingEditKeyRepositoryImpl.class,
        ListingModerationRepositoryImpl.class, PlotReviewRepositoryImpl.class, ListingMapperImpl.class,
        ReservationMapperImpl.class, PlotRegistryMapperImpl.class, SpringTransactionRunner.class, ClockConfig.class,
        JacksonAutoConfiguration.class, ListingPlotPicker.class, SellerTradingGate.class, ListingViews.class,
        ListingStatusChanges.class, CreateListingUseCaseImpl.class, ProductOwnership.class, UpdateListingUseCaseImpl.class,
        CloseListingUseCaseImpl.class, ReopenListingUseCaseImpl.class, ModerateListingUseCaseImpl.class,
        ReserveListingQuantityUseCaseImpl.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@Testcontainers(disabledWithoutDocker = true)
class ListingChangedEventIntegrationTest {

    @Container
    @ServiceConnection
    static MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.0");

    private static final String SELLER = "seller-1";
    private static final String LISTING = "0b3a9c1e-1111-4000-8000-000000000001";

    @Autowired private CreateListingUseCase create;
    @Autowired private UpdateListingUseCase update;
    @Autowired private CloseListingUseCase close;
    @Autowired private ReopenListingUseCase reopen;
    @Autowired private ModerateListingUseCase moderate;
    @Autowired private ReserveListingQuantityUseCase reserve;
    @Autowired private ListingRepository listingRepository;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private ObjectMapper objectMapper;
    @SpyBean private ProductDomainEventJpaRepository outbox;
    @MockBean private ProductRepository productRepository;
    @MockBean private CategoryRepository categoryRepository;
    @MockBean private UserEligibilityPort userEligibilityPort;
    @MockBean private SellerOrganizationPort organizationPort;
    @MockBean private UserContactPort userContactPort;

    private final AtomicInteger keys = new AtomicInteger();

    @BeforeEach
    void setUp() {
        jdbcTemplate.update("DELETE FROM product_domain_events");
        PlotFixtures.deletePlotsAndListings(jdbcTemplate);
        PlotFixtures.insertRegistryEntry(jdbcTemplate, PlotFixtures.PLOT_ID, SELLER);
        when(userEligibilityPort.load(anyString())).thenAnswer(inv -> Optional.of(
                new UserEligibility(inv.getArgument(0), "VERIFIED", null, null)));
        when(userContactPort.getEmail(SELLER)).thenReturn("seller@example.com");
        Product product = Product.create(new ProductId("product-1"), "Ca phe Robusta", "kg", "category-1",
                List.of("https://cdn.test/cover.jpg"), 2026, null, null);
        product.belongsTo(null, SELLER);
        when(productRepository.findById(new ProductId("product-1"))).thenReturn(Optional.of(product));
        when(categoryRepository.findById(new CategoryId("category-1"))).thenReturn(Optional.of(
                Category.reconstruct(new CategoryId("category-1"), "Ca phe", "ca phe", CategoryStatus.APPROVED, null,
                        SELLER, "seller@test", Commodity.COFFEE)));
    }

    private void listing() {
        listingRepository.save(Listing.create(new ListingId(LISTING), SELLER, new ProductId("product-1"),
                "Ca phe Robusta", "https://cdn.test/cover.jpg", new BigDecimal("50000"), new BigDecimal("1000"),
                new BigDecimal("50000.00"), PlotFixtures.onePlot(), GoodsFixtures.coffeeGoods()));
    }

    private static CreateListingRequest request() {
        return request(GoodsFixtures.robusta());
    }

    private static CreateListingRequest request(CoffeeQualitySpec spec) {
        return new CreateListingRequest("product-1", "Ca phe Robusta", "KG", new BigDecimal("40000"),
                new BigDecimal("1000"), "52000.00", List.of(PlotFixtures.PLOT_ID), "Buon Ma Thuot",
                CoffeeQualitySpecDto.from(spec), null, null, LocalDate.of(2026, 12, 1), null);
    }

    private String key() {
        return "key-" + keys.incrementAndGet();
    }

    private String token(String listingId) {
        return listingRepository.findById(new ListingId(listingId)).orElseThrow().getVersionToken();
    }

    private List<JsonNode> events() throws Exception {
        List<JsonNode> events = new ArrayList<>();
        for (String json : jdbcTemplate.queryForList("SELECT CAST(payload AS CHAR) FROM product_domain_events "
                + "WHERE event_type = 'listing.changed' AND status = 'PENDING' ORDER BY id", String.class)) {
            JsonNode event = objectMapper.readTree(json);
            FrozenSchemas.assertEvent("listingChanged", event);
            events.add(event);
        }
        return events;
    }

    private List<String> changeTypes() throws Exception {
        return events().stream().map(event -> event.at("/payload/changeType").asText()).toList();
    }

    private void assertLast(String changeType, String listingId) throws Exception {
        List<JsonNode> events = events();
        JsonNode event = events.get(events.size() - 1);
        assertThat(event.at("/payload/changeType").asText()).isEqualTo(changeType);
        assertThat(event.at("/payload/listingId").asText()).isEqualTo(listingId);
        assertThat(event.get("aggregateId").asText()).isEqualTo(listingId);
        assertThat(event.at("/payload/coffeeType").asText()).isEqualTo(CoffeeType.ROBUSTA.name());
        assertThat(event.at("/payload/listingVersionToken").asText()).isEqualTo(token(listingId));
    }

    @Test
    void create_publishesCreated_onceForARepeatedKey() throws Exception {
        String key = key();
        String listingId = create.execute(SELLER, key, request()).listing().listingId();
        create.execute(SELLER, key, request());

        assertThat(changeTypes()).containsExactly("CREATED");
        assertLast("CREATED", listingId);
    }

    @Test
    void sellerChanges_publishTheNewToken_onceForARepeatedKey() throws Exception {
        listing();
        String edit = key();
        update.execute(SELLER, LISTING, edit, request());
        assertLast("UPDATED", LISTING);
        update.execute(SELLER, LISTING, edit, request());

        String closing = key();
        close.execute(SELLER, LISTING, closing);
        assertLast("CLOSED", LISTING);
        close.execute(SELLER, LISTING, closing);
        // another key on a listing already closed changes nothing
        close.execute(SELLER, LISTING, key());

        reopen.execute(SELLER, LISTING, key());
        assertLast("REOPENED", LISTING);
        assertThat(changeTypes()).containsExactly("UPDATED", "CLOSED", "REOPENED");
    }

    @Test
    void anEditOfTheCoffeeType_alsoReachesTheRfqsOfTheOldType_onceForARepeatedKey() throws Exception {
        listing();
        CoffeeQualitySpec robusta = GoodsFixtures.robusta();
        CreateListingRequest arabica = request(new CoffeeQualitySpec(CoffeeType.ARABICA, robusta.moisturePercent(),
                robusta.foreignMatterPercent(), robusta.blackBrokenBeansPercent()));
        String edit = key();

        update.execute(SELLER, LISTING, edit, arabica);
        update.execute(SELLER, LISTING, edit, arabica);

        List<JsonNode> events = events();
        assertThat(events).extracting(event -> event.at("/payload/coffeeType").asText())
                .containsExactly("ROBUSTA", "ARABICA");
        assertThat(events).extracting(event -> event.at("/payload/changeType").asText()).containsOnly("UPDATED");
        assertThat(events).extracting(event -> event.at("/payload/listingVersionToken").asText())
                .containsOnly(token(LISTING));
        assertThat(events).extracting(event -> event.get("eventId").asText()).doesNotHaveDuplicates();

        // the type stays ARABICA: one event
        update.execute(SELLER, LISTING, key(), arabica);
        assertThat(events()).hasSize(3);
    }

    @Test
    void moderation_publishesBesideTheSellersMail() throws Exception {
        listing();
        String suspending = key();
        moderate.execute("op-1", LISTING, suspending, ListingModerationAction.SUSPEND, "Anh sai san pham");
        assertLast("SUSPENDED", LISTING);
        moderate.execute("op-1", LISTING, suspending, ListingModerationAction.SUSPEND, "Anh sai san pham");
        moderate.execute("op-1", LISTING, key(), ListingModerationAction.UNSUSPEND, "Da sua anh");
        assertLast("UNSUSPENDED", LISTING);

        assertThat(changeTypes()).containsExactly("SUSPENDED", "UNSUSPENDED");
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM product_domain_events WHERE event_type = "
                + "'notification.listing_moderation_requested'", Long.class)).isEqualTo(2);
    }

    @Test
    void aReservation_publishesNothing() throws Exception {
        listing();
        reserve.execute(new ReserveListingQuantityRequest("contract-1", LISTING, new BigDecimal("1000"),
                token(LISTING)));

        assertThat(events()).isEmpty();
    }

    @Test
    void whenTheEventCannotBeStored_theChangeIsRolledBack() {
        listing();
        String token = token(LISTING);
        doThrow(new IllegalStateException("outbox down")).when(outbox).save(any());
        try {
            assertThatThrownBy(() -> create.execute(SELLER, key(), request())).hasMessage("outbox down");
            assertThatThrownBy(() -> update.execute(SELLER, LISTING, key(), request())).hasMessage("outbox down");
            assertThatThrownBy(() -> close.execute(SELLER, LISTING, key())).hasMessage("outbox down");
        } finally {
            reset(outbox);
        }

        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM listings", Long.class)).isEqualTo(1);
        assertThat(token(LISTING)).isEqualTo(token);
    }
}
