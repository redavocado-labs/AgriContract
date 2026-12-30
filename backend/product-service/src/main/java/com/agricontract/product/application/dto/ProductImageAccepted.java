package com.agricontract.product.application.dto;

/** uploadProductImage's 202: imageUrl goes into imageUrls of a product and resolves once status is READY. */
public record ProductImageAccepted(String imageId, String imageUrl, String status) {
}
