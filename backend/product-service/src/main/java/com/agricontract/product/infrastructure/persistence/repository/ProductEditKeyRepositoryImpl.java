package com.agricontract.product.infrastructure.persistence.repository;

import com.agricontract.product.common.exception.WriteConflictException;
import com.agricontract.product.domain.model.vo.ProductId;
import com.agricontract.product.domain.repository.ProductEditKeyRepository;
import com.agricontract.product.infrastructure.persistence.entity.ProductEditKeyJpaEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class ProductEditKeyRepositoryImpl implements ProductEditKeyRepository {

    private final ProductEditKeyJpaRepository jpaRepository;

    @Override
    public Optional<EditKey> find(String sellerId, String idempotencyKey) {
        return jpaRepository.findBySellerIdAndIdempotencyKey(sellerId, idempotencyKey)
                .map(row -> new EditKey(new ProductId(row.getProductId()), row.getRequestFingerprint()));
    }

    @Override
    public void record(String sellerId, String idempotencyKey, EditKey editKey) {
        try {
            jpaRepository.saveAndFlush(ProductEditKeyJpaEntity.builder()
                    .sellerId(sellerId)
                    .idempotencyKey(idempotencyKey)
                    .productId(editKey.productId().value())
                    .requestFingerprint(editKey.requestFingerprint())
                    .build());
        } catch (DataIntegrityViolationException e) {
            throw new WriteConflictException("Idempotency-Key " + idempotencyKey + " was already used", e);
        }
    }
}
