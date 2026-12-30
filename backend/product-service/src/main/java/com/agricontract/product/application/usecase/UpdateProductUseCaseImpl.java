package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.ProductResponse;
import com.agricontract.product.application.dto.UpdateProductRequest;
import com.agricontract.product.application.port.TransactionRunner;
import com.agricontract.product.common.exception.IdempotencyKeyReusedException;
import com.agricontract.product.common.exception.ProductNotFoundException;
import com.agricontract.product.common.exception.WriteConflictException;
import com.agricontract.product.domain.model.Product;
import com.agricontract.product.domain.model.vo.ProductId;
import com.agricontract.product.domain.repository.ProductEditKeyRepository;
import com.agricontract.product.domain.repository.ProductEditKeyRepository.EditKey;
import com.agricontract.product.domain.repository.ProductRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * updateProduct (contract, #913): the owner replaces the writable fields, images included. Listings keep the values
 * they copied when they were created (design §8c), and contracts keep their frozen goods snapshot. An archived product
 * can still be edited, since its open listings show its images, and stays archived (#747).
 */
@Service
@RequiredArgsConstructor
public class UpdateProductUseCaseImpl implements UpdateProductUseCase {

    private final ProductRepository productRepository;
    private final ProductEditKeyRepository editKeyRepository;
    private final ProductOwnership ownership;
    private final ProductCategories categories;
    private final ProductImages images;
    private final ProductViews views;
    private final TransactionRunner transactionRunner;

    @Override
    public ProductResponse execute(String sellerId, String productId, String idempotencyKey,
                                   UpdateProductRequest request) {
        ListingRequests.requireIdempotencyKey(idempotencyKey);
        ProductId id = new ProductId(productId);
        // outside the transaction: it asks user-service, and the owner of a product never changes
        String organizationId = ownership.requireOwner(productRepository.findById(id)
                .orElseThrow(() -> new ProductNotFoundException(productId)), sellerId);
        String fingerprint = fingerprint(request);

        try {
            return transactionRunner.inTransaction(() -> editLocked(sellerId, organizationId, id,
                    idempotencyKey, request, fingerprint));
        } catch (WriteConflictException e) {
            // a concurrent request with the same key committed first; this one changed nothing
            return transactionRunner.inTransaction(() -> {
                Product product = productRepository.findById(id).orElseThrow(() -> e);
                return replayOf(sellerId, idempotencyKey, fingerprint, product).orElseThrow(() -> e);
            });
        }
    }

    private ProductResponse editLocked(String sellerId, String organizationId, ProductId id,
                                       String idempotencyKey, UpdateProductRequest request, String fingerprint) {
        Product product = productRepository.lockForEdit(id)
                .orElseThrow(() -> new ProductNotFoundException(id.value()));
        Optional<ProductResponse> replayed = replayOf(sellerId, idempotencyKey, fingerprint, product);
        if (replayed.isPresent()) {
            return replayed.get();
        }

        // only a new category is checked, so a category archived since does not block an image change
        if (!request.categoryId().equals(product.getCategoryId())) {
            categories.requireApprovedCoffee(request.categoryId());
        }
        List<String> currentImages = new ArrayList<>(product.getImages());
        product.edit(request.name(), request.unit(), request.categoryId(), request.imageUrls(), request.cropYear(),
                request.harvestSeason(), request.certifications());

        images.requireUsable(request.imageUrls(), currentImages, organizationId, sellerId);

        Product saved = productRepository.save(product);
        editKeyRepository.record(sellerId, idempotencyKey, new EditKey(id, fingerprint));
        return views.of(saved);
    }

    /**
     * An edit this seller already applied with this key: the product as it is now, with no second change. The same key
     * for another product or another body is 409.
     */
    private Optional<ProductResponse> replayOf(String sellerId, String idempotencyKey, String fingerprint,
                                               Product product) {
        Optional<EditKey> applied = editKeyRepository.find(sellerId, idempotencyKey);
        if (applied.isEmpty()) {
            return Optional.empty();
        }
        if (applied.get().equals(new EditKey(product.getProductId(), fingerprint))) {
            return Optional.of(views.of(product));
        }
        throw new IdempotencyKeyReusedException();
    }

    private static String fingerprint(UpdateProductRequest request) {
        List<String> parts = new ArrayList<>(Arrays.asList(request.name(), request.unit(), request.categoryId(),
                request.cropYear() == null ? null : request.cropYear().toString(),
                ListingRequests.blankToNull(request.harvestSeason()),
                // the counts keep an image from reading as a certification
                String.valueOf(request.imageUrls().size()),
                request.certifications() == null ? null : String.valueOf(request.certifications().size())));
        parts.addAll(request.imageUrls());
        if (request.certifications() != null) {
            parts.addAll(request.certifications());
        }
        return ListingRequests.fingerprint(parts);
    }
}
