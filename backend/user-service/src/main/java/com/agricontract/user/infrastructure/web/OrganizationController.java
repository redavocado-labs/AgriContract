package com.agricontract.user.infrastructure.web;

import com.agricontract.user.application.dto.AddApplicationDocumentsCommand;
import com.agricontract.user.application.dto.BankAccountNameLookupResult;
import com.agricontract.user.application.dto.MyOrganizationResponse;
import com.agricontract.user.application.dto.OrganizationApplicationReceipt;
import com.agricontract.user.application.dto.OrganizationApplicationStatusResponse;
import com.agricontract.user.application.dto.PublicOrganizationResponse;
import com.agricontract.user.application.dto.RepresentativeChangeCommand;
import com.agricontract.user.application.dto.SubmitOrganizationApplicationCommand;
import com.agricontract.user.application.usecase.AddOrganizationApplicationDocumentsUseCase;
import com.agricontract.user.application.usecase.GetMyOrganizationUseCase;
import com.agricontract.user.application.usecase.GetPublicOrganizationUseCase;
import com.agricontract.user.application.usecase.ListMyOrganizationApplicationsUseCase;
import com.agricontract.user.application.usecase.LookupBankAccountNameUseCase;
import com.agricontract.user.application.usecase.SubmitOrganizationApplicationUseCase;
import com.agricontract.user.application.usecase.SubmitRepresentativeChangeUseCase;
import com.agricontract.user.infrastructure.web.dto.AddApplicationDocumentsRequest;
import com.agricontract.user.infrastructure.web.dto.BankAccountLookupRequest;
import com.agricontract.user.infrastructure.web.dto.OrganizationApplicationRequest;
import com.agricontract.user.infrastructure.web.dto.RepresentativeChangeRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

// Organizations for BUYER/SELLER accounts (design §10.6, D132; SecurityConfig). The applicant is always the
// authenticated principal.
@RestController
@RequestMapping("/api/v1/organizations")
@RequiredArgsConstructor
public class OrganizationController {

    private final SubmitOrganizationApplicationUseCase submitUseCase;
    private final ListMyOrganizationApplicationsUseCase listMineUseCase;
    private final AddOrganizationApplicationDocumentsUseCase addDocumentsUseCase;
    private final GetMyOrganizationUseCase getMyOrganizationUseCase;
    private final GetPublicOrganizationUseCase getPublicOrganizationUseCase;
    private final SubmitRepresentativeChangeUseCase representativeChangeUseCase;
    private final LookupBankAccountNameUseCase lookupBankAccountNameUseCase;

    // The holder name for "this is my company's account" (D142), before the application or a change of account.
    @PostMapping("/bank-account-lookup")
    public BankAccountNameLookupResult lookupBankAccountName(@RequestBody @Valid BankAccountLookupRequest request,
                                                             @AuthenticationPrincipal String userId) {
        return lookupBankAccountNameUseCase.execute(userId, request.taxCode(), request.bankAccount().bankCode(),
                request.bankAccount().accountNumber());
    }

    @PostMapping("/applications")
    public ResponseEntity<OrganizationApplicationReceipt> submitOrganizationApplication(
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @RequestBody @Valid OrganizationApplicationRequest request,
            @AuthenticationPrincipal String userId) {
        OrganizationApplicationRequest.LegalRepresentative representative = request.legalRepresentative();
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(submitUseCase.execute(
                new SubmitOrganizationApplicationCommand(userId, idempotencyKey, request.taxCode(),
                        request.organizationType(), request.tradingRole(), request.applicantCapacity(),
                        request.documentIds().stream().map(id -> id.toLowerCase()).toList(),
                        request.confirmedTaxLookup(),
                        representative == null ? null : representative.fullName(),
                        representative == null ? null : representative.contact(),
                        request.requestedPermissions(), request.authorizationExpiresOn(),
                        request.bankAccount().bankCode(), request.bankAccount().accountNumber(),
                        request.confirmedBankAccount())));
    }

    @GetMapping("/applications/mine")
    public List<OrganizationApplicationStatusResponse> listMyOrganizationApplications(
            @AuthenticationPrincipal String userId) {
        return listMineUseCase.execute(userId);
    }

    @PostMapping("/applications/{applicationId}/documents")
    public ResponseEntity<Void> addOrganizationApplicationDocuments(
            @PathVariable UUID applicationId,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @RequestBody @Valid AddApplicationDocumentsRequest request,
            @AuthenticationPrincipal String userId) {
        addDocumentsUseCase.execute(new AddApplicationDocumentsCommand(userId, idempotencyKey,
                applicationId.toString(), request.documentIds().stream().map(id -> id.toLowerCase()).toList()));
        return ResponseEntity.status(HttpStatus.ACCEPTED).build();
    }

    @GetMapping("/me")
    public MyOrganizationResponse getMyOrganization(@AuthenticationPrincipal String userId) {
        return getMyOrganizationUseCase.execute(userId);
    }

    @PostMapping("/me/representative-changes")
    public ResponseEntity<OrganizationApplicationReceipt> submitRepresentativeChange(
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @RequestBody @Valid RepresentativeChangeRequest request,
            @AuthenticationPrincipal String userId) {
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(representativeChangeUseCase.execute(
                new RepresentativeChangeCommand(userId, idempotencyKey, request.newRepresentativeName(),
                        request.newRepresentativeUserId() == null ? null : request.newRepresentativeUserId().toLowerCase(),
                        request.newRepresentativeContact(),
                        request.documentIds().stream().map(id -> id.toLowerCase()).toList())));
    }

    @GetMapping("/{organizationId}")
    public PublicOrganizationResponse getPublicOrganization(@PathVariable UUID organizationId) {
        return getPublicOrganizationUseCase.execute(organizationId.toString());
    }
}
