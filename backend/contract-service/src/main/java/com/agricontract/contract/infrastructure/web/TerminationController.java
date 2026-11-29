package com.agricontract.contract.infrastructure.web;

import com.agricontract.contract.application.dto.MutualTerminationCommand;
import com.agricontract.contract.application.exception.UnauthorizedContractActionException;
import com.agricontract.contract.application.usecase.MutualTerminationUseCases;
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

    static void requireParty(Authentication auth) {
        boolean party = auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(role -> role.equals("ROLE_BUYER") || role.equals("ROLE_SELLER"));
        if (!party) {
            throw new UnauthorizedContractActionException("Only BUYER or SELLER can end a contract.");
        }
    }
}
