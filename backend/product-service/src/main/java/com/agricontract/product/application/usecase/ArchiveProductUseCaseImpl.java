package com.agricontract.product.application.usecase;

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

import java.time.Clock;
import java.util.List;
import java.util.Optional;

/**
 * archiveProduct (#747): the owner takes a product out of the picker; its listings and contracts are untouched. The
 * Idempotency-Key shares the updateProduct key space: a repeat answers again, the key of another request is 409, and
 * so is a new key for a product that is already archived.
 */
@Service
@RequiredArgsConstructor
public class ArchiveProductUseCaseImpl implements ArchiveProductUseCase {

    private static final String FINGERPRINT = ListingRequests.fingerprint(List.of("archive-product"));

    private final ProductRepository productRepository;
    private final ProductEditKeyRepository editKeyRepository;
    private final ProductOwnership ownership;
    private final TransactionRunner transactionRunner;
    private final Clock clock;

    @Override
    public void execute(String sellerId, String productId, String idempotencyKey) {
        ListingRequests.requireIdempotencyKey(idempotencyKey);
        ProductId id = new ProductId(productId);
        // outside the transaction: it asks user-service, and the owner of a product never changes
        ownership.requireOwner(productRepository.findById(id)
                .orElseThrow(() -> new ProductNotFoundException(productId)), sellerId);
        try {
            transactionRunner.inTransaction(() -> {
                Product product = productRepository.lockForEdit(id)
                        .orElseThrow(() -> new ProductNotFoundException(productId));
                if (!replayed(sellerId, idempotencyKey, id)) {
                    product.archive(clock.instant());
                    productRepository.save(product);
                    editKeyRepository.record(sellerId, idempotencyKey, new EditKey(id, FINGERPRINT));
                }
                return null;
            });
        } catch (WriteConflictException e) {
            // a concurrent request with the same key committed first; this one changed nothing
            if (!transactionRunner.inTransaction(() -> replayed(sellerId, idempotencyKey, id))) {
                throw e;
            }
        }
    }

    private boolean replayed(String sellerId, String idempotencyKey, ProductId id) {
        Optional<EditKey> applied = editKeyRepository.find(sellerId, idempotencyKey);
        if (applied.isEmpty()) {
            return false;
        }
        if (applied.get().equals(new EditKey(id, FINGERPRINT))) {
            return true;
        }
        throw new IdempotencyKeyReusedException();
    }
}
