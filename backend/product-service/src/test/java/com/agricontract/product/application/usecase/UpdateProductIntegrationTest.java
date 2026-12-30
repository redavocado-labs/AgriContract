package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.CreateProductRequest;
import com.agricontract.product.application.dto.ProductResponse;
import com.agricontract.product.application.dto.UpdateProductRequest;
import com.agricontract.product.application.port.SellerOrganizationPort;
import com.agricontract.product.application.port.SellerOrganizationPort.SellerMembership;
import com.agricontract.product.common.exception.CategoryNotApprovedException;
import com.agricontract.product.common.exception.IdempotencyKeyReusedException;
import com.agricontract.product.common.exception.NotProductOwnerException;
import com.agricontract.product.common.exception.ProductNotFoundException;
import com.agricontract.product.common.exception.UserServiceUnavailableException;
import com.agricontract.product.domain.model.Category;
import com.agricontract.product.domain.model.Product;
import com.agricontract.product.domain.model.vo.CategoryId;
import com.agricontract.product.domain.model.vo.Commodity;
import com.agricontract.product.domain.model.vo.ProductId;
import com.agricontract.product.domain.model.vo.SellerOrganization;
import com.agricontract.product.domain.repository.CategoryRepository;
import com.agricontract.product.domain.repository.ListingRepository;
import com.agricontract.product.domain.repository.ProductRepository;
import com.agricontract.product.infrastructure.config.ProductImageConfig;
import com.agricontract.product.infrastructure.persistence.SpringTransactionRunner;
import com.agricontract.product.infrastructure.persistence.mapper.ProductMapper;
import com.agricontract.product.infrastructure.persistence.repository.ProductEditKeyRepositoryImpl;
import com.agricontract.product.infrastructure.persistence.repository.ProductImageRepositoryImpl;
import com.agricontract.product.infrastructure.persistence.repository.ProductRepositoryImpl;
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
import static org.mockito.Mockito.when;

/**
 * updateProduct on real MySQL (#913, D132, D169): only a member with TRADE in the owning organization, or the account
 * that owns the product, changes it; Idempotency-Key replay. Not transactional per test, so callers really race.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({CreateProductUseCaseImpl.class, UpdateProductUseCaseImpl.class, ProductOwnership.class,
        ProductViews.class, ProductImages.class, ProductImageConfig.class,
        ProductImageRepositoryImpl.class,
        ProductCategories.class, ProductRepositoryImpl.class, ProductEditKeyRepositoryImpl.class,
        ProductMapper.class, SpringTransactionRunner.class, JacksonAutoConfiguration.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@TestPropertySource(properties = "product.image.public-base-url=https://gw.test")
@Testcontainers(disabledWithoutDocker = true)
class UpdateProductIntegrationTest {

    @Container
    @ServiceConnection
    static MySQLContainer<?> mysql = new MySQLContainer<>("mysql:8.0");

    private static final List<String> OLD_IMAGES = List.of(url(1));
    private static final List<String> NEW_IMAGES = List.of(url(2), url(3));

    @Autowired private CreateProductUseCase createProduct;
    @Autowired private UpdateProductUseCase updateProduct;
    @Autowired private ProductRepository productRepository;
    @Autowired private JdbcTemplate jdbc;
    @MockBean private SellerOrganizationPort organizationPort;
    @MockBean private CategoryRepository categoryRepository;
    @MockBean private ListingRepository listingRepository;

    @BeforeEach
    void setUp() {
        jdbc.update("DELETE FROM product_edit_keys");
        jdbc.update("DELETE FROM products");
        jdbc.update("DELETE FROM product_image");
        for (int n = 1; n <= 4; n++) {
            jdbc.update("INSERT INTO product_image (image_id, file_id, seller_organization_id, uploaded_by, "
                    + "idempotency_key, status, content_type, file_size, uploaded_at) VALUES (?, ?, 'org-1', 'owner', ?, "
                    + "'READY', 'image/png', 9, NOW(6))", id(n), id(n), id(n));
        }
        category("coffee", true);
        when(organizationPort.membershipOf(any())).thenReturn(Optional.empty());
        member("owner", "org-1", "TRADE");
        member("colleague", "org-1", "TRADE");
        member("signer", "org-1", "SIGN", "ADMINISTER");
        member("rival", "org-2", "TRADE");
    }

    private static String id(int n) {
        return "00000000-0000-4000-8000-00000000000" + n;
    }

    private static String url(int n) {
        return "https://gw.test/api/v1/product-images/" + id(n);
    }

    private void category(String id, boolean approved) {
        Category category = Category.propose(new CategoryId(id), id, id, "admin", "admin@test.com");
        if (approved) {
            category.approve(Commodity.COFFEE);
        }
        when(categoryRepository.findById(new CategoryId(id))).thenReturn(Optional.of(category));
    }

    private void member(String userId, String organizationId, String... permissions) {
        when(organizationPort.membershipOf(userId)).thenReturn(Optional.of(new SellerMembership(
                new SellerOrganization(organizationId, organizationId), false, "VERIFIED", Set.of(permissions))));
    }

    private String productOf(String sellerId) {
        return createProduct.execute(sellerId, new CreateProductRequest(null, "Robusta", "kg", "coffee", OLD_IMAGES,
                2026, "2026/27", List.of("4C"))).productId();
    }

    private static UpdateProductRequest body(String name, String categoryId) {
        return new UpdateProductRequest(name, "kg", categoryId, NEW_IMAGES, 2027, null, null);
    }

    private ProductResponse update(String sellerId, String productId) {
        return updateProduct.execute(sellerId, productId, UUID.randomUUID().toString(), body("Robusta S18", "coffee"));
    }

    private Product stored(String productId) {
        return productRepository.findById(new ProductId(productId)).orElseThrow();
    }

    private void assertRefused(String sellerId, String productId) {
        assertThatThrownBy(() -> update(sellerId, productId)).isInstanceOf(NotProductOwnerException.class);
        Product product = stored(productId);
        assertThat(product.getName()).isEqualTo("Robusta");
        assertThat(product.getImages()).isEqualTo(OLD_IMAGES);
    }

    @Test
    void owner_replacesEveryField_andTheOwnerStays() {
        String id = productOf("owner");

        ProductResponse updated = update("owner", id);

        assertThat(updated.images()).isEqualTo(NEW_IMAGES);
        Product product = stored(id);
        assertThat(product.getName()).isEqualTo("Robusta S18");
        assertThat(product.getImages()).isEqualTo(NEW_IMAGES);
        assertThat(product.getCropYear()).isEqualTo(2027);
        assertThat(product.getHarvestSeason()).isNull();
        assertThat(product.getCertifications()).isNull();
        assertThat(product.getSellerOrganizationId()).isEqualTo("org-1");
        assertThat(product.getCreatedBy()).isEqualTo("owner");
    }

    @Test
    void colleagueWithTrade_mayChangeIt_andCreatedByStays() {
        String id = productOf("owner");

        assertThat(update("colleague", id).images()).isEqualTo(NEW_IMAGES);
        assertThat(stored(id).getCreatedBy()).isEqualTo("owner");
    }

    @Test
    void colleagueWithoutTrade_otherOrganization_orNoOrganization_isRefused() {
        String id = productOf("owner");

        assertRefused("signer", id);
        assertRefused("rival", id);
        assertRefused("stranger", id);
    }

    @Test
    void creatorWhoMovedToAnotherOrganization_isRefused() {
        String id = productOf("owner");
        member("owner", "org-2", "TRADE");

        assertRefused("owner", id);
    }

    @Test
    void suspendedMember_orUnverifiedOrganization_isRefused() {
        String id = productOf("owner");
        SellerOrganization organization = new SellerOrganization("org-1", "org-1");
        when(organizationPort.membershipOf("owner")).thenReturn(Optional.of(
                new SellerMembership(organization, true, "VERIFIED", Set.of("TRADE"))));
        assertRefused("owner", id);
        when(organizationPort.membershipOf("owner")).thenReturn(Optional.of(
                new SellerMembership(organization, false, "LOCKED", Set.of("TRADE"))));
        assertRefused("owner", id);
    }

    @Test
    void sellerWithoutOrganization_ownsItThroughTheirAccount() {
        jdbc.update("UPDATE product_image SET seller_organization_id = NULL, uploaded_by = 'solo'");
        String id = productOf("solo");

        assertRefused("another-solo", id);
        assertRefused("rival", id);
        assertThat(update("solo", id).images()).isEqualTo(NEW_IMAGES);
    }

    @Test
    void productWithoutOwner_isRefusedForEveryone() {
        String id = productOf("owner");
        jdbc.update("UPDATE products SET seller_organization_id = NULL, created_by = NULL");

        assertRefused("owner", id);
        assertRefused("stranger", id);
    }

    @Test
    void unknownProduct_is404() {
        assertThatThrownBy(() -> update("owner", UUID.randomUUID().toString()))
                .isInstanceOf(ProductNotFoundException.class);
    }

    @Test
    void userServiceDown_changesNothing() {
        String id = productOf("owner");
        when(organizationPort.membershipOf("owner")).thenThrow(new UserServiceUnavailableException("down", null));

        assertThatThrownBy(() -> update("owner", id)).isInstanceOf(UserServiceUnavailableException.class);
        assertThat(stored(id).getImages()).isEqualTo(OLD_IMAGES);
    }

    @Test
    void newCategoryMustBeApproved_theCurrentOneIsNotCheckedAgain() {
        String id = productOf("owner");
        category("pending", false);
        assertThatThrownBy(() -> updateProduct.execute("owner", id, "key-1", body("Robusta", "pending")))
                .isInstanceOf(CategoryNotApprovedException.class);
        assertThat(stored(id).getImages()).isEqualTo(OLD_IMAGES);

        category("coffee", false);
        assertThat(update("owner", id).images()).isEqualTo(NEW_IMAGES);
    }

    @Test
    void sameKey_replaysWithoutUndoingALaterEdit_andAnotherBodyOrProductIs409() {
        String id = productOf("owner");
        updateProduct.execute("owner", id, "key-1", body("First", "coffee"));
        updateProduct.execute("owner", id, "key-2", body("Second", "coffee"));

        assertThat(updateProduct.execute("owner", id, "key-1", body("First", "coffee")).name()).isEqualTo("Second");
        assertThat(stored(id).getName()).isEqualTo("Second");
        assertThatThrownBy(() -> updateProduct.execute("owner", id, "key-1", body("Third", "coffee")))
                .isInstanceOf(IdempotencyKeyReusedException.class);
        String other = productOf("owner");
        assertThatThrownBy(() -> updateProduct.execute("owner", other, "key-1", body("First", "coffee")))
                .isInstanceOf(IdempotencyKeyReusedException.class);
    }

    private UpdateProductRequest withImages(String... urls) {
        return new UpdateProductRequest("Robusta", "kg", "coffee", List.of(urls), null, null, null);
    }

    @Test
    void aUrlTheProductAlreadyHas_isKept_butANewPastedLinkIsRefused() {
        String id = productOf("owner");
        String pasted = "https://cdn.test/from-before-uploads.jpg";
        jdbc.update("UPDATE products SET images = JSON_ARRAY(?)", pasted);

        assertThat(updateProduct.execute("owner", id, "key-1", withImages(pasted, url(4))).images())
                .containsExactly(pasted, url(4));
        assertThatThrownBy(() -> updateProduct.execute("owner", id, "key-2",
                withImages(pasted, "https://cdn.test/another.jpg"))).isInstanceOf(IllegalArgumentException.class);
        assertThat(stored(id).getImages()).containsExactly(pasted, url(4));
    }

    @Test
    void failedImage_orOneOfAnotherOrganization_isRefused_andChangesNothing() {
        String id = productOf("owner");
        jdbc.update("UPDATE product_image SET status = 'FAILED' WHERE image_id = ?", id(2));
        jdbc.update("UPDATE product_image SET seller_organization_id = 'org-2' WHERE image_id = ?", id(3));

        for (String url : List.of(url(2), url(3))) {
            assertThatThrownBy(() -> updateProduct.execute("owner", id, UUID.randomUUID().toString(), withImages(url)))
                    .isInstanceOf(IllegalArgumentException.class);
        }
        assertThat(stored(id).getImages()).isEqualTo(OLD_IMAGES);
    }

    @Test
    void sameKeySentAtOnce_isAppliedOnce_andBothSucceed() throws Exception {
        String id = productOf("owner");
        CyclicBarrier start = new CyclicBarrier(4);
        ExecutorService pool = Executors.newFixedThreadPool(4);
        try {
            List<Future<ProductResponse>> answers = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                answers.add(pool.submit(() -> {
                    start.await();
                    return updateProduct.execute("owner", id, "key-1", body("Once", "coffee"));
                }));
            }
            for (Future<ProductResponse> answer : answers) {
                assertThat(answer.get().name()).isEqualTo("Once");
            }
        } finally {
            pool.shutdownNow();
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM product_edit_keys", Integer.class)).isEqualTo(1);
    }
}
