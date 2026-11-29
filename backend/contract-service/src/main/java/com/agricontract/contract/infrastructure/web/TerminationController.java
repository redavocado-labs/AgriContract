package com.agricontract.contract.infrastructure.web;

import com.agricontract.contract.application.dto.MutualTerminationCommand;
import com.agricontract.contract.application.exception.UnauthorizedContractActionException;
import com.agricontract.contract.application.usecase.MutualTerminationUseCases;
import com.agricontract.contract.application.dto.ExecuteTerminationCommand;
import com.agricontract.contract.application.usecase.ExecuteTerminationUseCase;
import org.springframework.web.bind.annotation.RequestBody;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Contract termination by the parties (D105, golden-flow-api termination/*). BUYER or SELLER only; every other role
 * is 403 here, before the use case. Empty bodies, Idempotency-Key required, 204 on success.
 */
@RestController
@RequestMapping("/api/v1/contracts")
@RequiredArgsConstructor
public class TerminationController {
    private final MutualTerminationUseCases mutual;
    private final ExecuteTerminationUseCase breach;

    /** Records a proposal to end the contract by agreement and mails the other party; it lapses in 3 business days. */
    @PostMapping("/{contractId}/termination/mutual/propose")
    @Operation(summary = "Party: propose to end the contract by mutual agreement")
    public ResponseEntity<Void> proposeMutual(
            @PathVariable UUID contractId,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            Authentication auth) {
        requireParty(auth);
        mutual.propose(new MutualTerminationCommand(contractId.toString(), auth.getName(), idempotencyKey));
        return ResponseEntity.noContent().build();
    }

    /** The other party accepts: no-fault termination, money goes back, TERMINATED once escrow clears the lock. */
    @PostMapping("/{contractId}/termination/mutual/confirm")
    @Operation(summary = "Party: confirm the other party's proposal to end the contract")
    public ResponseEntity<Void> confirmMutual(
            @PathVariable UUID contractId,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            Authentication auth) {
        requireParty(auth);
        mutual.confirm(new MutualTerminationCommand(contractId.toString(), auth.getName(), idempotencyKey));
        return ResponseEntity.noContent().build();
    }

    public record ExecuteRequest(String terminationType, UUID attributionDecisionId, UUID breachCaseId) {
        public ExecuteRequest {
            if (!"TERMINATION_FOR_BREACH".equals(terminationType) || attributionDecisionId == null) {
                throw new IllegalArgumentException("TERMINATION_FOR_BREACH and attributionDecisionId are required.");
            }
        }

        @JsonAnySetter
        public void unknown(String field, Object value) {
            throw new IllegalArgumentException("Unknown field " + field);
        }
    }

    @PostMapping("/{contractId}/termination/execute")
    @Operation(summary = "Injured party: terminate based on a final fault decision")
    public ResponseEntity<Void> execute(@PathVariable UUID contractId, @RequestHeader("Idempotency-Key") UUID key,
                                        @RequestBody ExecuteRequest request, Authentication auth) {
        requireParty(auth);
        breach.execute(new ExecuteTerminationCommand(contractId.toString(), auth.getName(), key,
                request.attributionDecisionId().toString(),
                request.breachCaseId() == null ? null : request.breachCaseId().toString()));
        return ResponseEntity.noContent().build();
    }

    static void requireParty(Authentication auth) {
        boolean party = auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(role -> role.equals("ROLE_BUYER") || role.equals("ROLE_SELLER"));
        if (!party) {
            throw new UnauthorizedContractActionException("Only BUYER or SELLER can end a contract.");
        }
    }
}
