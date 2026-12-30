package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.CreateProductRequest;
import com.agricontract.product.application.dto.ProductImageBaseUrl;
import com.agricontract.product.application.dto.ProductResponse;
import com.agricontract.product.common.exception.CategoryNotApprovedException;
import com.agricontract.product.application.port.SellerOrganizationPort;
import com.agricontract.product.application.port.SellerOrganizationPort.SellerMembership;
import com.agricontract.product.common.exception.CategoryNotFoundException;
import com.agricontract.product.common.exception.NotProductOwnerException;
import com.agricontract.product.domain.model.Category;
import com.agricontract.product.domain.model.Product;
import com.agricontract.product.domain.model.vo.CategoryId;
import com.agricontract.product.domain.model.vo.CategoryStatus;
import com.agricontract.product.domain.model.vo.Commodity;
import com.agricontract.product.domain.model.vo.ProductId;
import com.agricontract.product.domain.model.vo.SellerOrganization;
import com.agricontract.product.domain.repository.CategoryRepository;
import com.agricontract.product.domain.model.vo.ProductImage;
import com.agricontract.product.domain.model.vo.ProductImageStatus;
import com.agricontract.product.domain.repository.ProductImageRepository;
import com.agricontract.product.domain.repository.ListingRepository;
import com.agricontract.product.domain.repository.ProductRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CreateProductUseCaseImplTest {

    @Mock private ProductRepository productRepository;
    @Mock private CategoryRepository categoryRepository;
    @Mock private ProductImageRepository imageRepository;

    @Mock private SellerOrganizationPort organizationPort;

    private CreateProductUseCase useCase;

    @BeforeEach
    void setUp() {
        useCase = new CreateProductUseCaseImpl(productRepository, new ProductCategories(categoryRepository),
                new ProductOwnership(organizationPort), new ProductImages(imageRepository,
                new ProductImageBaseUrl("https://gw.test/")),
                new ProductViews(categoryRepository, mock(ListingRepository.class)));
        lenient().when(imageRepository.findAllById(any())).thenReturn(List.of(image(SELLER, null, ProductImageStatus.READY)));
    }

    private static Product existing(String createdBy) {
        Product product = Product.create(new ProductId("product-1"), "Gao ST25", "kg", "category-1", IMAGES, null, null, null);
        product.belongsTo(null, createdBy);
        return product;
    }

    private static SellerMembership member(boolean suspended, String organizationStatus, String... permissions) {
        return new SellerMembership(new SellerOrganization("org-1", "HTX Ea Kar"), suspended, organizationStatus,
                Set.of(permissions));
    }

    private static final String SELLER = "seller-1";
    private static final String IMAGE_ID = "11111111-1111-4111-8111-111111111111";
    private static final List<String> IMAGES = List.of("https://gw.test/api/v1/product-images/" + IMAGE_ID);

    private static ProductImage image(String uploadedBy, String organizationId, ProductImageStatus status) {
        return new ProductImage(IMAGE_ID, "file-1", organizationId, uploadedBy, "key-1", status, "image/png", 9,
                Instant.EPOCH, null, null);
    }

    private void assertImageRefused(List<String> urls) {
        when(productRepository.findById(any())).thenReturn(Optional.empty());
        when(categoryRepository.findById(new CategoryId("category-1"))).thenReturn(Optional.of(approvedCategory()));

        assertThatThrownBy(() -> useCase.execute(SELLER,
                new CreateProductRequest(null, "Ca phe Robusta", "kg", "category-1", urls, null, null, null)))
                .isInstanceOf(IllegalArgumentException.class);
        verify(productRepository, never()).save(any());
    }

    @Test
    void execute_pastedLink_orUrlThatIsNotAnImageId_isRefused() {
        for (String url : List.of("https://cdn.test/a.jpg", "https://gw.test/api/v1/product-images/a.jpg",
                "https://other.test/api/v1/product-images/" + IMAGE_ID, IMAGES.get(0) + "?v=2")) {
            assertImageRefused(List.of(url));
        }
    }

    @Test
    void execute_imageThatDoesNotExist_isRefused() {
        when(imageRepository.findAllById(any())).thenReturn(List.of());
        assertImageRefused(IMAGES);
    }

    @Test
    void execute_imageOfAnotherAccountOrOrganization_isRefused() {
        when(imageRepository.findAllById(any())).thenReturn(List.of(image("seller-2", null, ProductImageStatus.READY)));
        assertImageRefused(IMAGES);
        when(imageRepository.findAllById(any())).thenReturn(List.of(image(SELLER, "org-9", ProductImageStatus.READY)));
        assertImageRefused(IMAGES);
    }

    @Test
    void execute_failedImage_isRefused() {
        when(imageRepository.findAllById(any())).thenReturn(List.of(image(SELLER, null, ProductImageStatus.FAILED)));
        assertImageRefused(IMAGES);
    }

    @Test
    void execute_colleaguesImageStillProcessing_isAccepted() {
        when(organizationPort.membershipOf(SELLER)).thenReturn(Optional.of(member(false, "VERIFIED", "TRADE")));
        when(imageRepository.findAllById(any()))
                .thenReturn(List.of(image("colleague", "org-1", ProductImageStatus.PROCESSING)));
        assertThat(savedProduct().getImages()).isEqualTo(IMAGES);
    }

    private Category approvedCategory() {
        Category category = Category.propose(new CategoryId("category-1"), "Gao", "gao", "admin", "admin@test.com");
        category.approve(Commodity.COFFEE);
        return category;
    }

    @Test
    void execute_approvedCategory_createsProduct() {
        when(productRepository.findById(any())).thenReturn(Optional.empty());
        when(categoryRepository.findById(new CategoryId("category-1"))).thenReturn(Optional.of(approvedCategory()));
        when(productRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        ProductResponse response = useCase.execute(SELLER,
                new CreateProductRequest("product-1", "Gao ST25", "kg", "category-1", IMAGES, null, null, null));

        assertThat(response.categoryId()).isEqualTo("category-1");
        assertThat(response.images()).isEqualTo(IMAGES);
    }

    @Test
    void execute_keepsSeasonData_blankHarvestSeasonIsNotDeclared() {
        when(productRepository.findById(any())).thenReturn(Optional.empty());
        when(categoryRepository.findById(new CategoryId("category-1"))).thenReturn(Optional.of(approvedCategory()));
        when(productRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        ProductResponse response = useCase.execute(SELLER, new CreateProductRequest("product-1", "Ca phe Robusta", "kg",
                "category-1", IMAGES, 2026, "  ", List.of("4C (cam ket)")));

        assertThat(response.cropYear()).isEqualTo(2026);
        assertThat(response.harvestSeason()).isNull();
        assertThat(response.certifications()).containsExactly("4C (cam ket)");
    }

    @Test
    void execute_categoryApprovedBeforeCommodityExisted_isNotCoffee() {
        when(productRepository.findById(any())).thenReturn(Optional.empty());
        Category legacy = Category.reconstruct(new CategoryId("category-1"), "Gao", "gao", CategoryStatus.APPROVED,
                null, "admin", "admin@test.com", null);
        when(categoryRepository.findById(new CategoryId("category-1"))).thenReturn(Optional.of(legacy));

        assertThatThrownBy(() -> useCase.execute(SELLER,
                new CreateProductRequest("product-1", "Gao ST25", "kg", "category-1", IMAGES, null, null, null)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("COFFEE");

        verify(productRepository, never()).save(any());
    }

    @Test
    void execute_legacyCategoryAfterOperatorAssignsCommodity_createsProduct() {
        when(productRepository.findById(any())).thenReturn(Optional.empty());
        Category legacy = Category.reconstruct(new CategoryId("category-1"), "Ca phe", "ca phe", CategoryStatus.APPROVED,
                null, "admin", "admin@test.com", null);
        legacy.assignCommodity(Commodity.COFFEE);
        when(categoryRepository.findById(new CategoryId("category-1"))).thenReturn(Optional.of(legacy));
        when(productRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        ProductResponse response = useCase.execute(SELLER,
                new CreateProductRequest("product-1", "Ca phe Robusta", "kg", "category-1", IMAGES, null, null, null));

        assertThat(response.categoryId()).isEqualTo("category-1");
        verify(productRepository).save(any());
    }

    @Test
    void execute_categoryNotFound_throws() {
        when(productRepository.findById(any())).thenReturn(Optional.empty());
        when(categoryRepository.findById(new CategoryId("missing"))).thenReturn(Optional.empty());

        assertThatThrownBy(() -> useCase.execute(SELLER,
                new CreateProductRequest("product-1", "Gao ST25", "kg", "missing", IMAGES, null, null, null)))
                .isInstanceOf(CategoryNotFoundException.class);

        verify(productRepository, never()).save(any());
    }

    @Test
    void execute_categoryPending_throwsNotApproved() {
        when(productRepository.findById(any())).thenReturn(Optional.empty());
        Category pending = Category.propose(new CategoryId("category-1"), "Gao", "gao", "admin", "admin@test.com");
        when(categoryRepository.findById(new CategoryId("category-1"))).thenReturn(Optional.of(pending));

        assertThatThrownBy(() -> useCase.execute(SELLER,
                new CreateProductRequest("product-1", "Gao ST25", "kg", "category-1", IMAGES, null, null, null)))
                .isInstanceOf(CategoryNotApprovedException.class);

        verify(productRepository, never()).save(any());
    }

    @Test
    void execute_sameIdSameAttributes_idempotentReturnsExisting() {
        when(productRepository.findById(new ProductId("product-1"))).thenReturn(Optional.of(existing(SELLER)));

        ProductResponse response = useCase.execute(SELLER,
                new CreateProductRequest("product-1", "Gao ST25", "kg", "category-1", IMAGES, null, null, null));

        assertThat(response.productId()).isEqualTo("product-1");
        verify(productRepository, never()).save(any());
        verify(categoryRepository, never()).findById(any());
    }

    @Test
    void execute_sameIdDifferentAttributes_throwsConflict() {
        when(productRepository.findById(new ProductId("product-1"))).thenReturn(Optional.of(existing(SELLER)));

        assertThatThrownBy(() -> useCase.execute(SELLER,
                new CreateProductRequest("product-1", "Gao khac", "kg", "category-1", IMAGES, null, null, null)))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void execute_sameIdOfAnotherSeller_isConflict_notAReplay() {
        when(productRepository.findById(new ProductId("product-1"))).thenReturn(Optional.of(existing("seller-2")));

        assertThatThrownBy(() -> useCase.execute(SELLER,
                new CreateProductRequest("product-1", "Gao ST25", "kg", "category-1", IMAGES, null, null, null)))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void execute_storesTheOrganizationAndTheCreator() {
        when(organizationPort.membershipOf(SELLER)).thenReturn(Optional.of(member(false, "VERIFIED", "TRADE")));
        assertThat(savedProduct().getSellerOrganizationId()).isEqualTo("org-1");
    }

    @Test
    void execute_sellerInNoOrganization_ownsItThroughTheirAccount() {
        when(organizationPort.membershipOf(SELLER)).thenReturn(Optional.empty());
        assertThat(savedProduct().getSellerOrganizationId()).isNull();
    }

    private Product savedProduct() {
        when(productRepository.findById(any())).thenReturn(Optional.empty());
        when(categoryRepository.findById(new CategoryId("category-1"))).thenReturn(Optional.of(approvedCategory()));
        when(productRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        useCase.execute(SELLER,
                new CreateProductRequest(null, "Ca phe Robusta", "kg", "category-1", IMAGES, null, null, null));
        ArgumentCaptor<Product> saved = ArgumentCaptor.forClass(Product.class);
        verify(productRepository).save(saved.capture());
        assertThat(saved.getValue().getCreatedBy()).isEqualTo(SELLER);
        return saved.getValue();
    }

    @Test
    void execute_memberWhoMayNotTrade_isRefused() {
        for (SellerMembership membership : List.of(member(false, "VERIFIED", "SIGN", "ADMINISTER"),
                member(true, "VERIFIED", "TRADE"), member(false, "LOCKED", "TRADE"))) {
            when(organizationPort.membershipOf(SELLER)).thenReturn(Optional.of(membership));

            assertThatThrownBy(() -> useCase.execute(SELLER,
                    new CreateProductRequest(null, "Ca phe Robusta", "kg", "category-1", IMAGES, null, null, null)))
                    .isInstanceOf(NotProductOwnerException.class);
        }
        verify(productRepository, never()).save(any());
    }
}
