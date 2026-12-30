package com.agricontract.product.infrastructure.web;

import com.agricontract.product.application.dto.CreateProductRequest;
import com.agricontract.product.application.dto.ProductResponse;
import com.agricontract.product.application.dto.UpdateProductRequest;
import com.agricontract.product.application.usecase.CreateProductUseCase;
import com.agricontract.product.application.usecase.GetProductUseCase;
import com.agricontract.product.application.usecase.UpdateProductUseCase;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/products")
@RequiredArgsConstructor
public class ProductController {

    private final CreateProductUseCase createProductUseCase;
    private final UpdateProductUseCase updateProductUseCase;
    private final GetProductUseCase getProductUseCase;

    // getProduct: public (permitted in SecurityConfig, gateway forwards a UUID id anonymously).
    @GetMapping("/{productId}")
    public ResponseEntity<ProductResponse> getProduct(@PathVariable String productId) {
        return ResponseEntity.ok(getProductUseCase.execute(productId));
    }

    @PreAuthorize("hasRole('SELLER')")
    @PostMapping
    public ResponseEntity<ProductResponse> createProduct(
            @RequestBody @Valid CreateProductRequest request,
            @RequestHeader("X-User-Id") String sellerId) {
        ProductResponse response = createProductUseCase.execute(sellerId, request);
        return ResponseEntity.status(201).body(response);
    }

    /** updateProduct (supplementary contract, #913): the owner replaces the writable fields, images included. */
    @PreAuthorize("hasRole('SELLER')")
    @PutMapping("/{productId}")
    public ResponseEntity<ProductResponse> updateProduct(
            @PathVariable String productId,
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @RequestBody @Valid UpdateProductRequest request,
            @RequestHeader("X-User-Id") String sellerId) {
        return ResponseEntity.ok(updateProductUseCase.execute(sellerId, productId, idempotencyKey, request));
    }
}
