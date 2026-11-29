package com.agricontract.contract.infrastructure.web;

import com.agricontract.contract.application.dto.ForceMajeureCommands;
import com.agricontract.contract.application.usecase.ClaimForceMajeureUseCase;
import com.agricontract.contract.application.usecase.ListForceMajeureClaimsForArbitrationUseCase;
import com.agricontract.contract.application.usecase.ResolveForceMajeureUseCase;
import com.agricontract.contract.application.exception.UnauthorizedContractActionException;
import com.agricontract.contract.infrastructure.web.dto.ForceMajeureClaimResponse;
import com.agricontract.contract.infrastructure.web.dto.ForceMajeureRequest;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * Force majeure (D127, #244): the SELLER claims, an ARBITRATOR decides and reads the queue. Roles are checked here
 * with no fallback (ADMIN and OPERATOR cannot decide); the contest goes through contestBreachDecision with the
 * forceMajeureClaimId.
 */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class ForceMajeureController {
    private final ClaimForceMajeureUseCase claim;
    private final ResolveForceMajeureUseCase resolve;
    private final ListForceMajeureClaimsForArbitrationUseCase list;
    private final ObjectMapper objectMapper;

    @PostMapping(path = "/contracts/{contractId}/milestones/{milestoneId}/force-majeure",
            consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(operationId = "claimForceMajeure", summary = "SELLER: claim force majeure on a milestone (D127)")
    public ResponseEntity<Void> claimForceMajeure(@PathVariable UUID contractId, @PathVariable UUID milestoneId,
                                                  @RequestHeader("Idempotency-Key") UUID idempotencyKey,
                                                  @RequestBody String body, Authentication auth) {
        requireRole(auth, "ROLE_SELLER", "Only the SELLER can claim force majeure.");
        claim.requireSellerOfMilestone(contractId.toString(), milestoneId.toString(), auth.getName());
        ForceMajeureRequest.Claim request = ForceMajeureRequest.Claim.parse(objectMapper, body);
        claim.execute(new ForceMajeureCommands.Claim(contractId.toString(), milestoneId.toString(), auth.getName(),
                idempotencyKey, request.eventKnownOn(), request.remainingQuantityKg(), request.lateReason(),
                request.evidenceFileIds(), request.consent().statementVersion(),
                request.consent().presentedContentHash()));
        return ResponseEntity.noContent().build();
    }

    @PostMapping(path = "/contracts/{contractId}/milestones/{milestoneId}/force-majeure/resolve",
            consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(operationId = "resolveForceMajeure", summary = "ARBITRATOR: approve or reject the claim (D127)")
    public ResponseEntity<Void> resolveForceMajeure(@PathVariable UUID contractId, @PathVariable UUID milestoneId,
                                                    @RequestHeader("Idempotency-Key") UUID idempotencyKey,
                                                    @RequestBody String body, Authentication auth) {
        requireRole(auth, "ROLE_ARBITRATOR", "Only an ARBITRATOR can decide a force majeure claim.");
        resolve.requireMilestoneOfContract(contractId.toString(), milestoneId.toString());
        ForceMajeureRequest.Resolve request = ForceMajeureRequest.Resolve.parse(objectMapper, body);
        resolve.execute(new ForceMajeureCommands.Resolve(contractId.toString(), milestoneId.toString(),
                auth.getName(), idempotencyKey, request.decision(), request.consent().statementVersion(),
                request.consent().presentedContentHash()));
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/arbitration/force-majeure")
    @Operation(operationId = "listForceMajeureClaimsForArbitration",
            summary = "ARBITRATOR: force majeure claims waiting for a decision (D127)")
    public ResponseEntity<ForceMajeureClaimResponse.Page> listForceMajeureClaimsForArbitration(
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size,
            Authentication auth) {
        requireRole(auth, "ROLE_ARBITRATOR", "Only an ARBITRATOR can read the force majeure queue.");
        return ResponseEntity.ok(ForceMajeureClaimResponse.Page.from(list.execute(page, size)));
    }

    private static void requireRole(Authentication auth, String role, String message) {
        boolean has = auth.getAuthorities().stream().map(GrantedAuthority::getAuthority).anyMatch(role::equals);
        if (!has) {
            throw new UnauthorizedContractActionException(message);
        }
    }
}
