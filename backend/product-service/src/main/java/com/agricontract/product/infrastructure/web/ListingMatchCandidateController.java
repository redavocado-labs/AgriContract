package com.agricontract.product.infrastructure.web;

import com.agricontract.product.application.dto.MatchCandidatePage;
import com.agricontract.product.application.dto.MatchCandidateQuery;
import com.agricontract.product.application.usecase.FindListingMatchCandidatesUseCase;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

// Service-to-service only (rfq-service); HeaderAuthenticationFilter rejects /internal/** without X-Internal-Secret
// and the gateway never routes it.
@RestController
@RequiredArgsConstructor
public class ListingMatchCandidateController {

    private final FindListingMatchCandidatesUseCase findListingMatchCandidatesUseCase;

    @PostMapping("/internal/v1/listings/match-candidates")
    public MatchCandidatePage findListingMatchCandidates(@Valid @RequestBody MatchCandidateQuery query) {
        return findListingMatchCandidatesUseCase.execute(query);
    }
}
