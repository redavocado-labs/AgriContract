package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.CoffeeQualitySpecDto;
import com.agricontract.product.application.dto.CreateListingRequest;
import com.agricontract.product.application.dto.CreatedListing;
import com.agricontract.product.application.dto.ProductPage;
import com.agricontract.product.application.dto.ProductResponse;
import com.agricontract.product.application.dto.UpdateProductRequest;
import com.agricontract.product.application.port.ListingChangePublisher;
import com.agricontract.product.application.port.SellerOrganizationPort;
import com.agricontract.product.application.port.SellerOrganizationPort.SellerMembership;
import com.agricontract.product.application.port.UserEligibilityPort;
import com.agricontract.product.application.dto.UserEligibility;
import com.agricontract.product.common.exception.ActorNotEligibleException;
import com.agricontract.product.common.exception.IdempotencyKeyReusedException;
import com.agricontract.product.common.exception.NotProductOwnerException;
import com.agricontract.product.common.exception.ProductNotFoundException;
import com.agricontract.product.common.exception.UserServiceUnavailableException;
import com.agricontract.product.domain.model.Listing;
import com.agricontract.product.domain.model.Product;
import com.agricontract.product.domain.model.vo.ListingId;
import com.agricontract.product.domain.model.vo.ProductId;
import com.agricontract.product.domain.model.vo.SellerOrganization;
import com.agricontract.product.domain.repository.ListingRepository;
import com.agricontract.product.domain.repository.PageQuery;
import com.agricontract.product.domain.repository.ProductRepository;
import com.agricontract.product.infrastructure.config.ClockConfig;
import com.agricontract.product.infrastructure.config.ProductImageConfig;
import com.agricontract.product.infrastructure.persistence.SpringTransactionRunner;
import com.agricontract.product.infrastructure.persistence.mapper.CategoryMapperImpl;
import com.agricontract.product.infrastructure.persistence.mapper.ListingMapperImpl;
import com.agricontract.product.infrastructure.persistence.mapper.PlotRegistryMapperImpl;
import com.agricontract.product.infrastructure.persistence.mapper.ProductMapper;
import com.agricontract.product.infrastructure.persistence.repository.CategoryRepositoryImpl;
import com.agricontract.product.infrastructure.persistence.repository.ListingRepositoryImpl;
import com.agricontract.product.infrastructure.persistence.repository.PlotRegistryRepositoryImpl;
import com.agricontract.product.infrastructure.persistence.repository.PlotReviewRepositoryImpl;
import com.agricontract.product.infrastructure.persistence.repository.ProductEditKeyRepositoryImpl;
import com.agricontract.product.infrastructure.persistence.repository.ProductImageRepositoryImpl;
import com.agricontract.product.infrastructure.persistence.repository.ProductRepositoryImpl;
import com.agricontract.product.testsupport.GoodsFixtures;
import com.agricontract.product.testsupport.PlotFixtures;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.jackson.JacksonAutoConfiguration;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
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
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

/**
 * #747 on real MySQL (design §8c): listMyProducts, archiveProduct, and createListing only with the seller's own
 * product that is not archived. Not transactional per test, so callers really race.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({ListMyProductsUseCaseImpl.class, ArchiveProductUseCaseImpl.class, UpdateProductUseCaseImpl.class,
        GetProductUseCaseImpl.class, CreateListingUseCaseImpl.class, ProductViews.class, ProductOwnership.class,
        ProductCategories.class, ProductImages.class, ProductImageConfig.class, SellerTradingGate.class,
        ListingPlotPicker.class, ListingViews.class, ProductRepositoryImpl.class, ProductEditKeyRepositoryImpl.class,
        ProductImageRepositoryImpl.class, CategoryRepositoryImpl.class, ListingRepositoryImpl.class,
        PlotRegistryRepositoryImpl.class, PlotReviewRepositoryImpl.class, ProductMapper.class,
        CategoryMapperImpl.class, ListingMapperImpl.class, PlotRegistryMapperImpl.class,
        SpringTransactionRunner.class, ClockConfig.class, JacksonAutoConfiguration.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@TestPropertySource(properties = "product.image.public-base-url=https://gw.test")
@Testcontainers(disabledWithoutDocker = true)
class SellerProductsIntegrationTest {

    @Container
    @ServiceConnection
    static MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.0");

    private static final String OLD_IMAGE = "https://cdn.test/old.jpg";
    private static final String NEW_IMAGE_ID = "00000000-0000-4000-8000-000000000001";
    private static final String NEW_IMAGE = "https://gw.test/api/v1/product-images/" + NEW_IMAGE_ID;

    @Autowired private ListMyProductsUseCase listMine;
    @Autowired private ArchiveProductUseCase archive;
    @Autowired private UpdateProductUseCase update;
    @Autowired private GetProductUseCase getProduct;
    @Autowired private CreateListingUseCase createListing;
    @Autowired private ListingViews listingViews;
    @Autowired private ProductRepository products;
    @Autowired private ListingRepository listings;
    @Autowired private JdbcTemplate jdbc;
    @MockBean private SellerOrganizationPort organizationPort;
    @MockBean private UserEligibilityPort eligibilityPort;
    @MockBean private ListingChangePublisher changePublisher;

    @BeforeEach
    void setUp() {
        PlotFixtures.deletePlotsAndListings(jdbc);
        for (String table : List.of("product_edit_keys", "products", "product_image", "categories")) {
            jdbc.update("DELETE FROM " + table);
        }
        jdbc.update("INSERT INTO categories (category_id, name, normalized_name, status, proposed_by, "
                + "proposed_by_email, commodity, created_at, updated_at) VALUES ('coffee', 'Cà phê nhân', "
                + "'ca phe nhan', 'APPROVED', 'x', 'x@example.test', 'COFFEE', NOW(6), NOW(6))");
        jdbc.update("INSERT INTO product_image (image_id, file_id, seller_organization_id, uploaded_by, "
                + "idempotency_key, status, content_type, file_size, uploaded_at) VALUES (?, 'file-1', 'org-1', "
                + "'owner', 'key', 'READY', 'image/png', 9, NOW(6))", NEW_IMAGE_ID);
        when(organizationPort.membershipOf(any())).thenReturn(Optional.empty());
        when(organizationPort.organizationOf(any())).thenCallRealMethod();
        when(eligibilityPort.load(anyString())).thenAnswer(call -> Optional.of(
                new UserEligibility(call.getArgument(0), "VERIFIED", null, null)));
        member("owner", "org-1", "TRADE");
        member("colleague", "org-1", "TRADE");
        member("signer", "org-1", "SIGN", "ADMINISTER");
        member("rival", "org-2", "TRADE");
    }

    // --- listMyProducts ---

    @Test
    void list_isTheOrganizationsProducts_newestFirst_withEveryOwnerField() {
        String first = product("Robusta S16", "org-1", "owner");
        String second = product("Robusta S18", "org-1", "colleague");
        product("Của đối thủ", "org-2", "rival");
        product("Không có chủ", null, null);

        for (String member : List.of("owner", "colleague", "signer")) {
            assertThat(mine(member).content()).extracting(ProductResponse::productId).containsExactly(second, first);
        }
        ProductResponse newest = mine("owner").content().get(0);
        assertThat(newest.categoryName()).isEqualTo("Cà phê nhân");
        assertThat(newest.archived()).isFalse();
        assertThat(newest.openListingCount()).isZero();
        assertThat(mine("stranger").content()).isEmpty();
    }

    @Test
    void list_ofASellerInNoOrganization_isTheirOwn_andStaysTheirsAfterTheyJoinOne() {
        String own = product("Riêng", null, "solo");
        product("Của người khác", null, "another-solo");
        assertThat(mine("solo").content()).extracting(ProductResponse::productId).containsExactly(own);

        // an organization product they created belongs to the organization, not to them
        product("Của tổ chức cũ", "org-1", "solo");
        assertThat(mine("solo").content()).extracting(ProductResponse::productId).containsExactly(own);

        String shared = product("Của tổ chức", "org-2", "rival");
        member("solo", "org-2", "TRADE");
        assertThat(mine("solo").content()).extracting(ProductResponse::productId).containsExactly(shared, own);
    }

    @Test
    void list_searchesTheName_literally_andPages() {
        for (int i = 1; i <= 3; i++) {
            product("Robusta " + i, "org-1", "owner");
        }
        product("Arabica 100%", "org-1", "owner");

        ProductPage page = listMine.execute("owner", "robusta", PageQuery.of(1, 2));
        assertThat(page.content()).extracting(ProductResponse::name).containsExactly("Robusta 1");
        assertThat(page.totalElements()).isEqualTo(3);
        assertThat(page.totalPages()).isEqualTo(2);
        assertThat(listMine.execute("owner", "%", PageQuery.of(0, 20)).content())
                .extracting(ProductResponse::name).containsExactly("Arabica 100%");
    }

    @Test
    void list_countsOpenListings_suspendedOnesIncluded_ofEveryMember() {
        String id = product("Robusta", "org-1", "owner");
        listing(id, "owner", "AVAILABLE");
        listing(id, "colleague", "PARTIALLY_COMMITTED");
        String suspended = listing(id, "owner", "AVAILABLE");
        jdbc.update("UPDATE listings SET suspended_at = NOW(6), suspended_reason = 'r', suspended_by = 'op'"
                + " WHERE listing_id = ?", suspended);
        listing(id, "owner", "CLOSED");
        listing(id, "owner", "PAUSED");

        assertThat(mine("owner").content().get(0).openListingCount()).isEqualTo(3);
    }

    @Test
    void list_whenUserServiceIsDown_fails_insteadOfLeavingProductsOut() {
        when(organizationPort.membershipOf("owner")).thenThrow(new UserServiceUnavailableException("down", null));

        assertThatThrownBy(() -> mine("owner")).isInstanceOf(UserServiceUnavailableException.class);
    }

    // --- archiveProduct ---

    @Test
    void archive_byAnyMemberWithTrade_keepsItInTheList_andItsListingsOnSale() {
        String id = product("Robusta", "org-1", "owner");
        String listing = listing(id, "owner", "AVAILABLE");

        archive.execute("colleague", id, "key-1");

        ProductResponse archived = mine("owner").content().get(0);
        assertThat(archived.archived()).isTrue();
        assertThat(archived.openListingCount()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT status FROM listings WHERE listing_id = ?", String.class, listing))
                .isEqualTo("AVAILABLE");
        // the public read says neither
        ProductResponse shown = getProduct.execute(id);
        assertThat(shown.archived()).isNull();
        assertThat(shown.openListingCount()).isNull();
        assertThat(shown.categoryName()).isEqualTo("Cà phê nhân");
    }

    @Test
    void archive_byAnyoneElse_isRefused_andUnknownIs404() {
        String id = product("Robusta", "org-1", "owner");
        String ownerless = product("Cũ", null, null);

        for (String caller : List.of("rival", "signer", "stranger")) {
            assertThatThrownBy(() -> archive.execute(caller, id, "key-1"))
                    .isInstanceOf(NotProductOwnerException.class);
        }
        assertThatThrownBy(() -> archive.execute("owner", ownerless, "key-1"))
                .isInstanceOf(NotProductOwnerException.class);
        assertThatThrownBy(() -> archive.execute("owner", UUID.randomUUID().toString(), "key-1"))
                .isInstanceOf(ProductNotFoundException.class);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM products WHERE archived_at IS NOT NULL", Integer.class))
                .isZero();
    }

    @Test
    void archive_sameKeyRepeats_aNewKeyOrTheKeyOfAnotherRequestIs409() {
        String id = product("Robusta", "org-1", "owner");
        String other = product("Arabica", "org-1", "owner");
        archive.execute("owner", id, "key-1");

        archive.execute("owner", id, "key-1");
        assertThatThrownBy(() -> archive.execute("owner", id, "key-2")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> archive.execute("owner", other, "key-1"))
                .isInstanceOf(IdempotencyKeyReusedException.class);
        assertThatThrownBy(() -> update.execute("owner", id, "key-1", body(OLD_IMAGE)))
                .isInstanceOf(IdempotencyKeyReusedException.class);
    }

    @Test
    void archive_sameKeySentAtOnce_isAppliedOnce_andAllSucceed() throws Exception {
        String id = product("Robusta", "org-1", "owner");
        CyclicBarrier start = new CyclicBarrier(4);
        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            List<Future<?>> answers = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                answers.add(pool.submit(() -> {
                    start.await();
                    archive.execute("owner", id, "key-1");
                    return null;
                }));
            }
            for (Future<?> answer : answers) {
                answer.get();
            }
        } finally {
            pool.shutdownNow();
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM product_edit_keys", Integer.class)).isEqualTo(1);
    }

    @Test
    void edit_ofAnArchivedProduct_works_showsTheNewImageOnItsOpenListing_andKeepsItArchived() {
        String id = product("Robusta", "org-1", "owner");
        String listing = listing(id, "owner", "AVAILABLE");
        archive.execute("owner", id, "key-1");

        update.execute("owner", id, "key-2", body(NEW_IMAGE));

        assertThat(listingViews.of(listings.findById(new ListingId(listing)).orElseThrow()).imageUrls())
                .containsExactly(NEW_IMAGE);
        assertThat(mine("owner").content().get(0).archived()).isTrue();
    }

    // --- createListing ---

    @Test
    void listing_takesOwnColleaguesAndAccountOwnedProducts() {
        assertThat(list("owner", product("Robusta", "org-1", "owner"), "key-1").created()).isTrue();
        assertThat(list("colleague", product("Robusta", "org-1", "owner"), "key-1").created()).isTrue();
        assertThat(list("solo", product("Robusta", null, "solo"), "key-1").created()).isTrue();
    }

    @Test
    void listing_ofAnotherOrganizationsOrOwnerlessProduct_isRefused_andCreatesNothing() {
        String owned = product("Robusta", "org-1", "owner");
        String ownerless = product("Robusta", null, null);

        assertThatThrownBy(() -> list("rival", owned, "key-1")).isInstanceOf(NotProductOwnerException.class);
        assertThatThrownBy(() -> list("solo", owned, "key-1")).isInstanceOf(NotProductOwnerException.class);
        assertThatThrownBy(() -> list("owner", ownerless, "key-1")).isInstanceOf(NotProductOwnerException.class);
        // no TRADE: the gate answers first, as before
        assertThatThrownBy(() -> list("signer", owned, "key-1")).isInstanceOf(ActorNotEligibleException.class);
        when(organizationPort.membershipOf("owner")).thenThrow(new UserServiceUnavailableException("down", null));
        assertThatThrownBy(() -> list("owner", owned, "key-1")).isInstanceOf(UserServiceUnavailableException.class);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM listings", Integer.class)).isZero();
    }

    @Test
    void listing_ofAnArchivedProduct_is400_afterTheReplayAndOwnerChecks() {
        String id = product("Robusta", "org-1", "owner");
        String created = list("owner", id, "key-1").listing().listingId();
        archive.execute("owner", id, "archive-key");

        CreatedListing repeat = list("owner", id, "key-1");
        assertThat(repeat.created()).isFalse();
        assertThat(repeat.listing().listingId()).isEqualTo(created);
        assertThatThrownBy(() -> list("owner", id, "key-2")).isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("archived");
        assertThatThrownBy(() -> list("rival", id, "key-2")).isInstanceOf(NotProductOwnerException.class);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM listings", Integer.class)).isEqualTo(1);
    }

    @Test
    void listing_replay_isAnsweredEvenIfTheProductIsNoLongerTheirs() {
        String id = product("Robusta", "org-1", "owner");
        String created = list("owner", id, "key-1").listing().listingId();
        jdbc.update("UPDATE products SET seller_organization_id = 'org-2'");

        assertThat(list("owner", id, "key-1").listing().listingId()).isEqualTo(created);
    }

    // --- helpers ---

    private void member(String userId, String organizationId, String... permissions) {
        when(organizationPort.membershipOf(userId)).thenReturn(Optional.of(new SellerMembership(
                new SellerOrganization(organizationId, organizationId), false, "VERIFIED", Set.of(permissions))));
    }

    private ProductPage mine(String userId) {
        return listMine.execute(userId, null, PageQuery.of(0, 20));
    }

    private String product(String name, String organizationId, String createdBy) {
        String id = UUID.randomUUID().toString();
        Product product = Product.create(new ProductId(id), name, "kg", "coffee", List.of(OLD_IMAGE), 2026, null,
                null);
        product.belongsTo(organizationId, createdBy);
        products.save(product);
        return id;
    }

    private void plotOf(String sellerId) {
        String plot = "plot-" + sellerId;
        if (jdbc.queryForObject("SELECT COUNT(*) FROM plot_registry_entry WHERE registry_entry_id = ?", Integer.class,
                plot) == 0) {
            PlotFixtures.insertRegistryEntry(jdbc, plot, sellerId);
        }
    }

    private String listing(String productId, String sellerId, String status) {
        plotOf(sellerId);
        String id = UUID.randomUUID().toString();
        listings.save(Listing.create(new ListingId(id), sellerId, new ProductId(productId), "Robusta", OLD_IMAGE,
                new BigDecimal("50000"), new BigDecimal("1000"), new BigDecimal("50000.00"),
                List.of(PlotFixtures.listingPlot("plot-" + sellerId)), GoodsFixtures.coffeeGoods()));
        jdbc.update("UPDATE listings SET status = ? WHERE listing_id = ?", status, id);
        return id;
    }

    private CreatedListing list(String sellerId, String productId, String key) {
        plotOf(sellerId);
        return createListing.execute(sellerId, key, new CreateListingRequest(productId, "Robusta", "KG",
                new BigDecimal("40000"), new BigDecimal("1000"), "52000.00", List.of("plot-" + sellerId),
                "Buon Ma Thuot", CoffeeQualitySpecDto.from(GoodsFixtures.robusta()), null, null,
                LocalDate.of(2026, 12, 1), null));
    }

    private static UpdateProductRequest body(String image) {
        return new UpdateProductRequest("Robusta", "kg", "coffee", List.of(image), 2026, null, null);
    }
}
