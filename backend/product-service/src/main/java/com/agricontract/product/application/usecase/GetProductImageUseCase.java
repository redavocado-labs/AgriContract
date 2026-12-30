package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.ProductImageContent;

/** getProductImage (supplementary contract, #839): public, READY images only. */
public interface GetProductImageUseCase {
    ProductImageContent execute(String imageId);
}
