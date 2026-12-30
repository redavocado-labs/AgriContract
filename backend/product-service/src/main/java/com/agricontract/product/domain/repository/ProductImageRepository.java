package com.agricontract.product.domain.repository;

import com.agricontract.product.domain.model.vo.ProductImage;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/** The images sellers uploaded for their products (#839). */
public interface ProductImageRepository {

    Optional<ProductImage> findById(String imageId);

    List<ProductImage> findAllById(Collection<String> imageIds);

    /**
     * The image stored as this file, with a write lock until the transaction ends on the row, or on the gap where it
     * would be, so an insert of that image waits for the caller.
     */
    Optional<ProductImage> lockByFileId(String fileId);

    /** The image a seller stored with this Idempotency-Key, if any: a repeat returns it instead of a second image. */
    Optional<ProductImage> findByUploaderAndKey(String uploadedBy, String idempotencyKey);

    /** Insert only; the same file or the same (uploader, key) twice is WriteConflictException. */
    void insert(ProductImage image);

    void update(ProductImage image);
}
