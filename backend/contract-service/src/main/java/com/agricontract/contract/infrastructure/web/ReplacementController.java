package com.agricontract.contract.infrastructure.web;

import com.agricontract.contract.application.access.ContractAction;
import com.agricontract.contract.application.dto.ReplacementCommand;
import com.agricontract.contract.application.usecase.ReplacementUseCases;
import com.agricontract.contract.infrastructure.terms.JcsTermsCanonicalizer;
import com.agricontract.contract.infrastructure.web.dto.CoffeeContractResponse;
import com.agricontract.contract.infrastructure.web.dto.ReplacementProposalRequest;
import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** Mutual replacement (D128, golden-flow-api replacement/*). BUYER or SELLER only, Idempotency-Key required. */
@RestController
@RequestMapping("/api/v1/contracts")
@RequiredArgsConstructor
public class ReplacementController {
    private final ReplacementUseCases replacements;
    private final JcsTermsCanonicalizer termsReader;

    /** Creates the replacement draft with the new terms (201 with the draft); the other party must confirm it. */
    @PostMapping(value = "/{contractId}/replacement/propose", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Party: propose to replace an ACTIVE contract with new terms")
    public ResponseEntity<CoffeeContractResponse> propose(@PathVariable UUID contractId,
                                                          @RequestHeader("Idempotency-Key") UUID idempotencyKey,
                                                          @RequestBody String body, Authentication auth) {
        ContractAction.END_CONTRACT.requireAllowed(CallerRoles.of(auth));
        ReplacementProposalRequest request = termsReader.readStrict(body, ReplacementProposalRequest.class)
                .requireComplete();
        ReplacementUseCases.Result result = replacements.propose(new ReplacementCommand(contractId.toString(),
                auth.getName(), idempotencyKey, request.listingId().toString(), request.terms()));
        return ResponseEntity.status(201).body(CoffeeContractResponse.from(result.draft()));
    }

    /** The other party consents; the draft can then be signed, and its second signature commits the replacement. */
    @PostMapping("/{contractId}/replacement/confirm")
    @Operation(summary = "Party: confirm the other party's replacement proposal")
    public ResponseEntity<Void> confirm(@PathVariable UUID contractId,
                                        @RequestHeader("Idempotency-Key") UUID idempotencyKey, Authentication auth) {
        ContractAction.END_CONTRACT.requireAllowed(CallerRoles.of(auth));
        replacements.confirm(ReplacementCommand.confirm(contractId.toString(), auth.getName(), idempotencyKey));
        return ResponseEntity.noContent().build();
    }
}
