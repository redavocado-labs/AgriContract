package com.agricontract.contract.application.usecase;

import com.agricontract.contract.application.dto.ForceMajeureCommands;
import com.agricontract.contract.domain.repository.BreachCaseRepository;
import com.agricontract.contract.domain.repository.ForceMajeureClaimRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * listForceMajeureClaimsForArbitration (D127): the force majeure claims across all contracts that wait for an
 * ARBITRATOR (REPORTED, UNDER_REVIEW, contested ones included), oldest claimedAt first. Role checked at the endpoint.
 */
@Service
@RequiredArgsConstructor
public class ListForceMajeureClaimsForArbitrationUseCase {
    private final ForceMajeureClaimRepository claims;
    private final BreachCaseRepository breachCases;

    public ForceMajeureCommands.ClaimPage execute(int page, int size) {
        if (page < 0) {
            throw new IllegalArgumentException("page must be 0 or more");
        }
        if (size < 1 || size > 100) {
            throw new IllegalArgumentException("size must be between 1 and 100");
        }
        ForceMajeureClaimRepository.Page found = claims.findOpenPage(page, size);
        var content = found.content().stream().map(c -> new ForceMajeureCommands.ClaimView(c,
                breachCases.findById(c.forceMajeureClaimId()).orElseThrow())).toList();
        int totalPages = (int) ((found.totalElements() + size - 1) / size);
        return new ForceMajeureCommands.ClaimPage(content, page, size, found.totalElements(), totalPages);
    }
}
