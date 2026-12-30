package com.agricontract.product.infrastructure.persistence.repository;

import com.agricontract.product.infrastructure.persistence.entity.ProductImageJpaEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;

public interface ProductImageJpaRepository extends JpaRepository<ProductImageJpaEntity, String> {

    // a locking read of a missing row locks the gap on uk_product_image_file, so an insert of that file waits
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT i FROM ProductImageJpaEntity i WHERE i.fileId = :fileId")
    Optional<ProductImageJpaEntity> lockByFileId(@Param("fileId") String fileId);

    Optional<ProductImageJpaEntity> findByUploadedByAndIdempotencyKey(String uploadedBy, String idempotencyKey);
}
