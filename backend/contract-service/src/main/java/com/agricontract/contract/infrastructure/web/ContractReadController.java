package com.agricontract.contract.infrastructure.web;

import com.agricontract.contract.application.access.ContractAction;
import com.agricontract.contract.application.dto.ContractReadViews.FileKind;
import com.agricontract.contract.application.usecase.GetCounterpartyContactUseCase;
import com.agricontract.contract.application.usecase.ListContractBreachCasesUseCase;
import com.agricontract.contract.application.usecase.ListContractFilesUseCase;
import com.agricontract.contract.application.usecase.ListContractTimelineUseCase;
import com.agricontract.contract.application.usecase.ListTermsRevisionsUseCase;
import com.agricontract.contract.infrastructure.web.dto.BreachCaseResponse;
import com.agricontract.contract.infrastructure.web.dto.ContractReadResponses;
import io.swagger.v3.oas.annotations.Operation;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * The lists of one contract (#1052): files, timeline, terms revisions, breach cases, and the other party's contact
 * (D186). The role is checked here (403), then the use case checks the contract (404) and the party (403).
 */
@RestController
@RequestMapping("/api/v1/contracts/{contractId}")
@RequiredArgsConstructor
public class ContractReadController {
    private final ListContractFilesUseCase files;
    private final ListContractTimelineUseCase timeline;
    private final ListTermsRevisionsUseCase termsRevisions;
    private final ListContractBreachCasesUseCase breachCases;
    private final GetCounterpartyContactUseCase contact;

    @GetMapping("/files")
    @Operation(operationId = "listContractFiles", summary = "Party or ARBITRATOR: every file of the contract")
    public ResponseEntity<List<ContractReadResponses.FileRow>> listContractFiles(
            @PathVariable UUID contractId, @RequestParam(required = false) FileKind kind, Authentication auth) {
        ContractAction.READ_CONTRACT_FILES.requireAllowed(CallerRoles.of(auth));
        return ResponseEntity.ok(files.execute(contractId.toString(), kind, auth.getName(), CallerRoles.of(auth))
                .stream().map(ContractReadResponses.FileRow::from).toList());
    }

    @GetMapping("/timeline")
    @Operation(operationId = "listContractTimeline", summary = "Party or staff: what happened on the contract")
    public ResponseEntity<List<ContractReadResponses.TimelineEntry>> listContractTimeline(
            @PathVariable UUID contractId, Authentication auth) {
        ContractAction.READ_TIMELINE.requireAllowed(CallerRoles.of(auth));
        return ResponseEntity.ok(timeline.execute(contractId.toString(), auth.getName(), CallerRoles.of(auth))
                .stream().map(ContractReadResponses.TimelineEntry::from).toList());
    }

    @GetMapping("/terms-revisions")
    @Operation(operationId = "listContractTermsRevisions", summary = "Party: who changed which term")
    public ResponseEntity<List<ContractReadResponses.TermsRevision>> listContractTermsRevisions(
            @PathVariable UUID contractId, Authentication auth) {
        ContractAction.READ_TERMS_REVISIONS.requireAllowed(CallerRoles.of(auth));
        return ResponseEntity.ok(termsRevisions.execute(contractId.toString(), auth.getName(), CallerRoles.of(auth))
                .stream().map(ContractReadResponses.TermsRevision::from).toList());
    }

    @GetMapping("/breach-cases")
    @Operation(operationId = "listContractBreachCases", summary = "Party or staff: the contract's breach cases")
    public ResponseEntity<BreachCaseResponse.Page> listContractBreachCases(
            @PathVariable UUID contractId, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size, Authentication auth) {
        ContractAction.READ_CONTRACT_BREACH_CASES.requireAllowed(CallerRoles.of(auth));
        return ResponseEntity.ok(BreachCaseResponse.Page.from(breachCases.execute(contractId.toString(), page, size,
                auth.getName(), CallerRoles.of(auth))));
    }

    /** Personal data: never cached. */
    @GetMapping("/counterparty-contact")
    @Operation(operationId = "getCounterpartyContact", summary = "Party: the other party's phone and address")
    public ResponseEntity<ContractReadResponses.Contact> getCounterpartyContact(@PathVariable UUID contractId,
                                                                                Authentication auth) {
        ContractAction.READ_COUNTERPARTY_CONTACT.requireAllowed(CallerRoles.of(auth));
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ContractReadResponses.Contact.from(
                contact.execute(contractId.toString(), auth.getName(), CallerRoles.of(auth))));
    }
}
