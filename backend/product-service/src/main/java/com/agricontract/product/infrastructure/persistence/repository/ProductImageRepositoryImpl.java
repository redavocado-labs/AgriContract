package com.agricontract.product.infrastructure.persistence.repository;

import com.agricontract.product.common.exception.WriteConflictException;
import com.agricontract.product.domain.model.vo.ProductImage;
import com.agricontract.product.domain.repository.ProductImageRepository;
import com.agricontract.product.infrastructure.persistence.entity.ProductImageJpaEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

@Repository
@RequiredArgsConstructor
public class ProductImageRepositoryImpl implements ProductImageRepository {

    private final ProductImageJpaRepository jpaRepository;

    @Override
    public Optional<ProductImage> findById(String imageId) {
        return jpaRepository.findById(imageId).map(ProductImageRepositoryImpl::toDomain);
    }

    @Override
    public List<ProductImage> findAllById(Collection<String> imageIds) {
        return jpaRepository.findAllById(imageIds).stream().map(ProductImageRepositoryImpl::toDomain).toList();
    }

    @Override
    @Transactional
    public Optional<ProductImage> lockByFileId(String fileId) {
        return jpaRepository.lockByFileId(fileId).map(ProductImageRepositoryImpl::toDomain);
    }

    @Override
    public Optional<ProductImage> findByUploaderAndKey(String uploadedBy, String idempotencyKey) {
        return jpaRepository.findByUploadedByAndIdempotencyKey(uploadedBy, idempotencyKey)
                .map(ProductImageRepositoryImpl::toDomain);
    }

    @Override
    @Transactional
    public void insert(ProductImage image) {
        try {
            jpaRepository.saveAndFlush(toEntity(image));
        } catch (DataIntegrityViolationException e) {
            throw new WriteConflictException("Product image " + image.imageId() + " is already recorded", e);
        }
    }

    @Override
    @Transactional
    public void update(ProductImage image) {
        jpaRepository.saveAndFlush(toEntity(image));
    }

    private static ProductImageJpaEntity toEntity(ProductImage image) {
        return ProductImageJpaEntity.builder()
                .imageId(image.imageId())
                .fileId(image.fileId())
                .sellerOrganizationId(image.sellerOrganizationId())
                .uploadedBy(image.uploadedBy())
                .idempotencyKey(image.idempotencyKey())
                .status(image.status())
                .contentType(image.contentType())
                .fileSize(image.fileSize())
                .uploadedAt(utc(image.uploadedAt()))
                .scannedAt(utc(image.scannedAt()))
                .failureReason(image.failureReason())
                .build();
    }

    private static ProductImage toDomain(ProductImageJpaEntity e) {
        return new ProductImage(e.getImageId(), e.getFileId(), e.getSellerOrganizationId(), e.getUploadedBy(),
                e.getIdempotencyKey(), e.getStatus(), e.getContentType(), e.getFileSize(),
                e.getUploadedAt().toInstant(ZoneOffset.UTC),
                e.getScannedAt() == null ? null : e.getScannedAt().toInstant(ZoneOffset.UTC), e.getFailureReason());
    }

    private static LocalDateTime utc(Instant instant) {
        return instant == null ? null : LocalDateTime.ofInstant(instant, ZoneOffset.UTC);
    }
}
