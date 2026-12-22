package com.agricontract.product.infrastructure.web;

import com.agricontract.product.application.dto.ListingOwnerResponse;
import com.agricontract.product.application.usecase.GetListingOwnerUseCase;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

// Service-to-service only (conversation-service); HeaderAuthenticationFilter rejects /internal/** without
// X-Internal-Secret and the gateway never routes it.
@RestController
@RequiredArgsConstructor
public class ListingOwnerController {

    private final GetListingOwnerUseCase getListingOwnerUseCase;

    @GetMapping("/internal/v1/listings/{listingId}/owner")
    public ListingOwnerResponse getListingOwnerInternal(@PathVariable UUID listingId) {
        return getListingOwnerUseCase.execute(listingId.toString());
    }
}
