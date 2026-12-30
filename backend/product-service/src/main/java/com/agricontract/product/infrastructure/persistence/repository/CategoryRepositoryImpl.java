package com.agricontract.product.infrastructure.persistence.repository;

import com.agricontract.product.common.exception.DuplicateCategoryException;
import com.agricontract.product.domain.event.DomainEvent;
import com.agricontract.product.domain.model.Category;
import com.agricontract.product.domain.model.vo.CategoryId;
import com.agricontract.product.domain.model.vo.CategoryStatus;
import com.agricontract.product.domain.repository.CategoryListing;
import com.agricontract.product.domain.repository.CategoryRepository;
import com.agricontract.product.domain.repository.PageQuery;
import com.agricontract.product.infrastructure.persistence.entity.CategoryJpaEntity;
import com.agricontract.product.infrastructure.persistence.entity.ProductDomainEventJpaEntity;
import com.agricontract.product.infrastructure.persistence.mapper.CategoryMapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.ZoneOffset;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

@Repository
@RequiredArgsConstructor
public class CategoryRepositoryImpl implements CategoryRepository {

    private final CategoryJpaRepository categoryJpaRepository;
    private final ProductDomainEventJpaRepository eventRepository;
    private final CategoryMapper categoryMapper;
    private final ProductJpaRepository productJpaRepository;
    private final ObjectMapper objectMapper;

    @Override
    @Transactional
    public Category save(Category category) {
        CategoryJpaEntity entity = categoryMapper.toJpaEntity(category);
        categoryJpaRepository.findByCategoryId(category.getCategoryId().value())
                .ifPresent(existing -> {
                    entity.setId(existing.getId());
                    // created_at is not updatable; keep it on the merged entity so a read in the same
                    // transaction does not see null
                    entity.setCreatedAt(existing.getCreatedAt());
                });

        try {
            // flush so uq_categories_normalized_name and the version check trip here, not at commit
            categoryJpaRepository.saveAndFlush(entity);
        } catch (DataIntegrityViolationException e) {
            throw new DuplicateCategoryException(category.getName());
        } catch (OptimisticLockingFailureException e) {
            // #993: another request decided it first; the same 409 STATE_CONFLICT as deciding it after the fact.
            // Nothing is written: no row change and no category.* event.
            throw new IllegalStateException("Category " + category.getCategoryId().value()
                    + " was changed by another request; reload it");
        }

        String categoryId = category.getCategoryId().value();
        List<DomainEvent> events = category.pullDomainEvents();
        events.stream().map(event -> toOutboxEntity(event, categoryId)).forEach(eventRepository::save);

        return category;
    }

    @Override
    public Optional<Category> findById(CategoryId categoryId) {
        return categoryJpaRepository.findByCategoryId(categoryId.value())
                .map(categoryMapper::toDomain);
    }

    @Override
    public Optional<CategoryListing> findListingById(CategoryId categoryId) {
        return categoryJpaRepository.findByCategoryId(categoryId.value())
                .map(entity -> listings(List.of(entity)).get(0));
    }

    @Override
    public Map<String, String> findNames(Collection<String> categoryIds) {
        if (categoryIds.isEmpty()) {
            return Map.of();
        }
        return categoryJpaRepository.findByCategoryIdIn(categoryIds).stream()
                .collect(Collectors.toMap(CategoryJpaEntity::getCategoryId, CategoryJpaEntity::getName));
    }

    @Override
    public Optional<Category> findByNormalizedName(String normalizedName) {
        return categoryJpaRepository.findByNormalizedName(normalizedName)
                .map(categoryMapper::toDomain);
    }

    @Override
    public List<Category> findAllApprovedOrderByName() {
        return categoryJpaRepository.findByStatusOrderByNameAscCategoryIdAsc(CategoryStatus.APPROVED).stream()
                .map(categoryMapper::toDomain)
                .toList();
    }

    private ProductDomainEventJpaEntity toOutboxEntity(DomainEvent event, String aggregateId) {
        try {
            String payload = objectMapper.writeValueAsString(event);
            return ProductDomainEventJpaEntity.builder()
                    .eventId(event.getEventId().toString())
                    .eventType(event.getEventType())
                    .aggregateId(aggregateId)
                    .payload(payload)
                    .status(ProductDomainEventJpaEntity.Status.PENDING)
                    .build();
        } catch (JsonProcessingException ex) {
            throw new RuntimeException("Failed to serialize domain event: " + event.getEventType(), ex);
        }
    }

    @Override
    public List<CategoryListing> findProposedBy(String userId) {
        return listings(categoryJpaRepository.findByProposedByOrderByCreatedAtDescCategoryIdDesc(userId));
    }

    @Override
    public List<CategoryListing> findForReview(CategoryStatus status, String nameContains, PageQuery page) {
        // the PENDING queue is worked oldest first; every other view reads by name
        Sort order = status == CategoryStatus.PENDING
                ? Sort.by(Sort.Order.asc("createdAt"), Sort.Order.asc("categoryId"))
                : Sort.by(Sort.Order.asc("name"), Sort.Order.asc("categoryId"));
        return listings(categoryJpaRepository.findForReview(status, LikePatterns.contains(nameContains),
                PageRequest.of(page.page(), page.size(), order)));
    }

    @Override
    public long countForReview(CategoryStatus status, String nameContains) {
        return categoryJpaRepository.countForReview(status, LikePatterns.contains(nameContains));
    }

    private List<CategoryListing> listings(List<CategoryJpaEntity> entities) {
        if (entities.isEmpty()) {
            return List.of();
        }
        Map<String, Long> counts = new HashMap<>();
        for (Object[] row : productJpaRepository.countByCategoryIds(
                entities.stream().map(CategoryJpaEntity::getCategoryId).toList())) {
            counts.put((String) row[0], ((Number) row[1]).longValue());
        }
        return entities.stream().map(e -> new CategoryListing(categoryMapper.toDomain(e),
                e.getCreatedAt() == null ? null : e.getCreatedAt().toInstant(ZoneOffset.UTC),
                counts.getOrDefault(e.getCategoryId(), 0L))).toList();
    }
}
