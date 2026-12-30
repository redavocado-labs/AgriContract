package com.agricontract.product.domain.model.vo;

import java.time.Instant;

/**
 * One image a seller uploaded for their products (design §8c, #839).
 *
 * @param sellerOrganizationId null when the seller was in no organization; the image is then their account's
 */
public record ProductImage(String imageId, String fileId, String sellerOrganizationId, String uploadedBy,
                           String idempotencyKey, ProductImageStatus status, String contentType, long fileSize,
                           Instant uploadedAt, Instant scannedAt, String failureReason) {

    public ProductImage scanned(boolean ready, String reason, Instant at) {
        return new ProductImage(imageId, fileId, sellerOrganizationId, uploadedBy, idempotencyKey,
                ready ? ProductImageStatus.READY : ProductImageStatus.FAILED, contentType, fileSize, uploadedAt, at,
                ready ? null : reason);
    }

    /** Same rule as Product.isOwnedBy: the organization decides when there is one, else the uploading account. */
    public boolean belongsTo(String organizationId, String userId) {
        return sellerOrganizationId != null
                ? sellerOrganizationId.equals(organizationId)
                : uploadedBy.equals(userId);
    }
}
