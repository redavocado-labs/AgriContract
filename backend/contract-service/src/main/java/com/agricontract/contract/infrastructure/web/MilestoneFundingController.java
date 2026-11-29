package com.agricontract.contract.infrastructure.web;

import com.agricontract.contract.application.exception.UnauthorizedContractActionException;
import com.agricontract.contract.application.usecase.RetryMilestoneFundingUseCase;
import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequiredArgsConstructor
public class MilestoneFundingController {
    private final RetryMilestoneFundingUseCase retry;

    @PostMapping("/api/v1/contracts/{contractId}/milestones/{milestoneId}/funding/retry")
    @Operation(summary = "Operator: retry the failed milestone funding lock")
    public ResponseEntity<Void> retry(@PathVariable UUID contractId, @PathVariable UUID milestoneId,
                                      @RequestHeader("Idempotency-Key") UUID key, Authentication actor) {
        if (actor.getAuthorities().stream().noneMatch(a -> a.getAuthority().equals("ROLE_OPERATOR"))) {
            throw new UnauthorizedContractActionException("Only OPERATOR can retry milestone funding.");
        }
        retry.execute(contractId.toString(), milestoneId.toString(), actor.getName(), key);
        return ResponseEntity.noContent().build();
    }
}
