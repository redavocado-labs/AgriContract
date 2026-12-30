package com.agricontract.product.application.usecase;

import com.agricontract.product.application.dto.ProductImageContent;
import com.agricontract.product.application.port.PlotFileStore;
import com.agricontract.product.common.exception.ProductImageNotFoundException;
import com.agricontract.product.domain.model.vo.ProductImage;
import com.agricontract.product.domain.model.vo.ProductImageStatus;
import com.agricontract.product.domain.repository.ProductImageRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class GetProductImageUseCaseImpl implements GetProductImageUseCase {

    private final ProductImageRepository imageRepository;
    private final PlotFileStore fileStore;

    @Override
    public ProductImageContent execute(String imageId) {
        ProductImage image = imageRepository.findById(imageId)
                .filter(i -> i.status() == ProductImageStatus.READY)
                .orElseThrow(ProductImageNotFoundException::new);
        PlotFileStore.FileContent content = fileStore.open(image.fileId());
        // the type checked at upload, not whatever the store answers: this body is served to anonymous browsers
        return new ProductImageContent(image.contentType(), content.contentLength(), content.body());
    }
}
