package com.agricontract.product.infrastructure.web;

import com.agricontract.product.application.dto.ProductImageAccepted;
import com.agricontract.product.application.dto.ProductImageContent;
import com.agricontract.product.application.dto.ProductImageUpload;
import com.agricontract.product.application.usecase.GetProductImageUseCase;
import com.agricontract.product.application.usecase.UploadProductImageUseCase;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.time.Duration;

/** Product images (supplementary contract, #839): sellers upload them, everybody reads the READY ones. */
@RestController
@RequestMapping("/api/v1/product-images")
@RequiredArgsConstructor
public class ProductImageController {

    private final UploadProductImageUseCase uploadProductImageUseCase;
    private final GetProductImageUseCase getProductImageUseCase;

    /**
     * uploadProductImage: the raw JPEG/PNG body, at most 5 MiB. The headers are checked by the use case, so a missing
     * or wrong one is the contract's 400 rather than Spring's 415.
     */
    @PreAuthorize("hasRole('SELLER')")
    @PostMapping
    public ResponseEntity<ProductImageAccepted> uploadProductImage(
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @RequestHeader(value = HttpHeaders.CONTENT_TYPE, required = false) String contentType,
            @RequestHeader("X-User-Id") String sellerId,
            HttpServletRequest request) throws IOException {
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(uploadProductImageUseCase.execute(
                new ProductImageUpload(sellerId, idempotencyKey, contentType, request.getContentLengthLong(),
                        request.getInputStream())));
    }

    /** getProductImage: public (permitted in SecurityConfig). The image of an id never changes, so it is immutable. */
    @GetMapping("/{imageId}")
    public ResponseEntity<InputStreamResource> getProductImage(@PathVariable String imageId) {
        ProductImageContent image = getProductImageUseCase.execute(imageId);
        ResponseEntity.BodyBuilder response = ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(image.contentType()))
                .cacheControl(CacheControl.maxAge(Duration.ofDays(365)).cachePublic().immutable())
                .header("X-Content-Type-Options", "nosniff");
        if (image.contentLength() >= 0) {
            response.contentLength(image.contentLength());
        }
        return response.body(new InputStreamResource(image.body()));
    }
}
