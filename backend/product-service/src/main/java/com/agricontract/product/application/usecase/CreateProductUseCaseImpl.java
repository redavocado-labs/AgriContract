package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.CreateProductRequest;
import com.agricontract.product.application.dto.ProductResponse;
import com.agricontract.product.common.exception.WriteConflictException;
import com.agricontract.product.domain.model.Product;
import com.agricontract.product.domain.model.vo.ProductId;
import com.agricontract.product.domain.repository.ProductRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class CreateProductUseCaseImpl implements CreateProductUseCase {

    private final ProductRepository productRepository;
    private final ProductCategories categories;
    private final ProductOwnership ownership;
    private final ProductImages images;
    private final ProductViews views;

    @Override
    public ProductResponse execute(String sellerId, CreateProductRequest request) {
        String organizationId = ownership.organizationForNewProduct(sellerId);
        ProductId productId = (request.productId() != null && !request.productId().isBlank())
                ? new ProductId(request.productId())
                : new ProductId(UUID.randomUUID().toString());

        Optional<ProductResponse> matched = assertSameRequestOrConflict(sellerId, productId, request);
        if (matched.isPresent()) {
            return matched.get();
        }

        categories.requireApprovedCoffee(request.categoryId());

        Product product = Product.create(productId, request.name(), request.unit(), request.categoryId(),
                request.imageUrls(), request.cropYear(), request.harvestSeason(), request.certifications());
        images.requireUsable(request.imageUrls(), Set.of(), organizationId, sellerId);
        product.belongsTo(organizationId, sellerId);

        Product saved;
        try {
            saved = productRepository.save(product);
        } catch (WriteConflictException e) {
            return assertSameRequestOrConflict(sellerId, productId, request).orElseThrow(() -> e);
        }

        return views.of(saved);
    }

    private Optional<ProductResponse> assertSameRequestOrConflict(String sellerId, ProductId productId,
                                                                  CreateProductRequest request) {
        Product existing = productRepository.findById(productId).orElse(null);
        if (existing == null) {
            return Optional.empty();
        }
        // another seller's product with the same id is a conflict, never this seller's replay
        if (sellerId.equals(existing.getCreatedBy()) &&
                existing.getName().equals(request.name()) &&
                existing.getUnit().equals(request.unit()) &&
                Objects.equals(existing.getCategoryId(), request.categoryId()) &&
                Objects.equals(existing.getImages(), request.imageUrls()) &&
                Objects.equals(existing.getCropYear(), request.cropYear()) &&
                Objects.equals(existing.getHarvestSeason(), blankToNull(request.harvestSeason())) &&
                Objects.equals(existing.getCertifications(), request.certifications())) {
            return Optional.of(views.of(existing));
        }
        throw new IllegalStateException("Product " + productId.value() + " already exists with different attributes");
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
