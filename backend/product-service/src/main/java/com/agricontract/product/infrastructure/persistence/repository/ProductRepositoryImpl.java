package com.agricontract.product.infrastructure.persistence.repository;

import com.agricontract.product.common.exception.WriteConflictException;
import com.agricontract.product.domain.model.Product;
import com.agricontract.product.domain.model.vo.ProductId;
import com.agricontract.product.domain.repository.OwnedProductFilter;
import com.agricontract.product.domain.repository.PageQuery;
import com.agricontract.product.domain.repository.ProductRepository;
import com.agricontract.product.infrastructure.persistence.entity.ProductJpaEntity;
import com.agricontract.product.infrastructure.persistence.mapper.ProductMapper;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class ProductRepositoryImpl implements ProductRepository {
    private final ProductJpaRepository productJpaRepository;
    private final ProductMapper productMapper;
    private final EntityManager entityManager;

    @Override
    @Transactional
    public Product save(Product product) {
        ProductJpaEntity entity = productMapper.toJpaEntity(product);
        productJpaRepository.findByProductId(product.getProductId().value())
                .ifPresent(existing -> entity.setId(existing.getId()));

        try {
            // flush so a constraint violation surfaces here, not at commit
            return productMapper.toDomain(productJpaRepository.saveAndFlush(entity));
        } catch (DataIntegrityViolationException e) {
            throw new WriteConflictException("Product " + product.getProductId().value() + " could not be written", e);
        }
    }

    @Override
    public Optional<Product> findById(ProductId productId) {
        return productJpaRepository.findByProductId(productId.value()).map(productMapper::toDomain);
    }

    @Override
    public Optional<Product> lockForEdit(ProductId productId) {
        return productJpaRepository.lockByProductId(productId.value()).map(entity -> {
            // the request may have loaded the row before the lock; a query alone would return that older state
            entityManager.refresh(entity);
            return productMapper.toDomain(entity);
        });
    }

    @Override
    public List<Product> findAllById(Collection<ProductId> productIds) {
        if (productIds.isEmpty()) {
            return List.of();
        }
        return productJpaRepository.findByProductIdIn(productIds.stream().map(ProductId::value).distinct().toList())
                .stream().map(productMapper::toDomain).toList();
    }

    @Override
    public List<Product> findOwned(OwnedProductFilter filter, PageQuery page) {
        return productJpaRepository.findOwned(filter.organizationId(), filter.userId(), pattern(filter),
                PageRequest.of(page.page(), page.size())).stream().map(productMapper::toDomain).toList();
    }

    @Override
    public long countOwned(OwnedProductFilter filter) {
        return productJpaRepository.countOwned(filter.organizationId(), filter.userId(), pattern(filter));
    }

    private static String pattern(OwnedProductFilter filter) {
        return filter.nameContains() == null ? null : LikePatterns.contains(filter.nameContains());
    }
}
