package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.ProductImageAccepted;
import com.agricontract.product.application.dto.ProductImageUpload;

/** uploadProductImage (supplementary contract, #839). */
public interface UploadProductImageUseCase {
    ProductImageAccepted execute(ProductImageUpload upload);
}
