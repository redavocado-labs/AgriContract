package com.agricontract.product.application.usecase;

public interface ArchiveProductUseCase {
    void execute(String sellerId, String productId, String idempotencyKey);
}
