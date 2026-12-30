package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.ProductResponse;
import com.agricontract.product.application.dto.UpdateProductRequest;

public interface UpdateProductUseCase {
    ProductResponse execute(String sellerId, String productId, String idempotencyKey, UpdateProductRequest request);
}
