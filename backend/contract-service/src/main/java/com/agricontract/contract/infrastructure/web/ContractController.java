package com.agricontract.contract.infrastructure.web;

import com.agricontract.contract.application.dto.*;
import com.agricontract.contract.application.usecase.*;
import com.agricontract.contract.common.PaginatedResponse;
import com.agricontract.contract.application.exception.UnauthorizedContractActionException;
import com.agricontract.contract.infrastructure.terms.JcsTermsCanonicalizer;
import com.agricontract.contract.infrastructure.web.dto.*;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/contracts")
@RequiredArgsConstructor
public class ContractController {

    private final CreateContractUseCase createContractUseCase;
    private final GetContractUseCase getContractUseCase;
    private final ListContractsUseCase listContractsUseCase;
    private final ExportContractsUseCase exportContractsUseCase;
    private final UpdateContractTermsUseCase updateContractTermsUseCase;
    private final WithdrawOfferUseCase withdrawOfferUseCase;
    private final JcsTermsCanonicalizer termsReader;

    /** Revise coffee terms before the first signature (#93). Body is ContractTermsInput, read strictly. */
    @PatchMapping(path = "/{contractId}/terms", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Revise coffee contract terms before the first signature")
    public ResponseEntity<CoffeeContractResponse> updateTerms(
            @PathVariable UUID contractId,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @RequestBody String body,
            Authentication auth) {
        boolean buyerOrSeller = auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(role -> role.equals("ROLE_BUYER") || role.equals("ROLE_SELLER"));
        if (!buyerOrSeller) {
            throw new UnauthorizedContractActionException("Only BUYER or SELLER can revise contract terms.");
        }
        CoffeeContractView view = updateContractTermsUseCase.execute(new UpdateContractTermsCommand(
                contractId.toString(), auth.getName(), idempotencyKey, termsReader.readInput(body)));
        return ResponseEntity.ok(CoffeeContractResponse.from(view));
    }

    /**
     * WITHDRAW_OFFER (#233): either party ends the offer before the second signature. Empty body, 204; a replay of
     * the same Idempotency-Key is 204 again, after the second signature (or once ended) 409.
     */
    @PostMapping("/{contractId}/withdraw")
    @Operation(summary = "Party: withdraw an offer before the second signature")
    public ResponseEntity<Void> withdrawOffer(
            @PathVariable UUID contractId,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            Authentication auth) {
        boolean buyerOrSeller = auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(role -> role.equals("ROLE_BUYER") || role.equals("ROLE_SELLER"));
        if (!buyerOrSeller) {
            throw new UnauthorizedContractActionException("Only BUYER or SELLER can withdraw an offer.");
        }
        withdrawOfferUseCase.execute(new WithdrawOfferCommand(contractId.toString(), auth.getName(), idempotencyKey));
        return ResponseEntity.noContent().build();
    }

    /**
     * createContract (#232): a BUYER offers on an approved coffee listing. The listing quantity is reserved at
     * product-service before the OFFERED contract is stored; a retry with the same Idempotency-Key returns the same
     * contract. Body is CreateContractRequest, read strictly; the response is the unwrapped ContractResponse (D32).
     */
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(summary = "Offer a coffee contract on a listing, reserving its quantity first")
    public ResponseEntity<CoffeeContractResponse> offerContract(
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @RequestBody String body,
            Authentication auth) {
        boolean buyer = auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch("ROLE_BUYER"::equals);
        if (!buyer) {
            throw new UnauthorizedContractActionException("Only a BUYER can offer a contract.");
        }
        CreateContractRequest request = termsReader.readStrict(body, CreateContractRequest.class).requireComplete();
        CreateContractUseCase.Result result = createContractUseCase.execute(new CreateContractCommand(
                auth.getName(), idempotencyKey, request.listingId().toString(), request.listingVersionToken(),
                request.terms(), request.offerValidityOrDefault()));
        // A replay answers like the first call, so a client that lost the 201 sees the same response.
        return ResponseEntity.status(201).body(CoffeeContractResponse.from(result.contract()));
    }

    /**
     * A coffee contract is the frozen ContractResponse without a wrapper (D32), so the client gets the terms and
     * signedContentHash it must present to /sign/initiate. A Phase 1 row (no coffee terms) answers its old body,
     * also unwrapped, until the Phase 1 cleanup.
     */
    @GetMapping("/{contractId}")
    @Operation(summary = "Get a contract: terms as stored and the signedContentHash to present when signing")
    public ResponseEntity<?> getContract(
            @PathVariable String contractId,
            Authentication auth) {
        boolean isAdmin = auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch("ROLE_ADMIN"::equals);
        ContractDetail detail = getContractUseCase.execute(contractId, auth.getName(), isAdmin);
        return detail.isCoffee()
                ? ResponseEntity.ok(CoffeeContractResponse.from(detail.coffee()))
                : ResponseEntity.ok(detail.legacy());
    }

    @GetMapping
    @Operation(summary = "List contracts for the authenticated user with optional status filter and pagination")
    public ResponseEntity<PaginatedResponse<ContractResponse>> listContracts(
            @ModelAttribute @Valid ListContractsRequest request,
            Authentication auth) {
        PagedResult<ContractResponse> result =
                listContractsUseCase.execute(request.toFilter(auth.getName()), request.toPageQuery());
        return ResponseEntity.ok(PaginatedResponse.from(result));
    }

    /** exportMyContracts (#856): the contracts of listContracts for the same filters, as a CSV download. */
    @GetMapping(path = "/export", produces = "text/csv")
    @Operation(summary = "Party: download my contracts as CSV with the filters of the list")
    public ResponseEntity<byte[]> exportMyContracts(
            @ModelAttribute @Valid ExportContractsRequest request,
            Authentication auth) {
        boolean buyerOrSeller = auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(role -> role.equals("ROLE_BUYER") || role.equals("ROLE_SELLER"));
        if (!buyerOrSeller) {
            throw new UnauthorizedContractActionException("Only BUYER or SELLER can export contracts.");
        }
        byte[] csv = ContractCsv.of(auth.getName(), exportContractsUseCase.execute(request.toFilter(auth.getName())));
        String filename = "hop-dong-" + LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")) + ".csv";
        return ResponseEntity.ok()
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.attachment().filename(filename).build().toString())
                .body(csv);
    }

}
