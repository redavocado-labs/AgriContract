package com.agricontract.user.infrastructure.web;

import com.agricontract.user.application.dto.AccountRecoveryDetailResponse;
import com.agricontract.user.application.dto.AccountRecoveryRequestResponse;
import com.agricontract.user.application.dto.DecideAccountRecoveryCommand;
import com.agricontract.user.application.usecase.DecideAccountRecoveryRequestUseCase;
import com.agricontract.user.application.usecase.DownloadAccountRecoveryDocumentUseCase;
import com.agricontract.user.application.usecase.GetAccountRecoveryRequestUseCase;
import com.agricontract.user.application.usecase.ListAccountRecoveryRequestsUseCase;
import com.agricontract.user.domain.model.vo.AccountRecoveryStatus;
import com.agricontract.user.domain.model.vo.RecoveryDocumentType;
import com.agricontract.user.infrastructure.web.dto.AccountRecoveryDecisionRequest;
import com.agricontract.user.infrastructure.web.dto.AccountRecoveryRequestPageResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.InputStreamResource;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

// The OPERATOR's account recovery queue (design §14; SecurityConfig: OPERATOR only).
@RestController
@RequestMapping("/api/v1/admin/account-recovery/requests")
@RequiredArgsConstructor
public class AdminAccountRecoveryController {

    private final ListAccountRecoveryRequestsUseCase listUseCase;
    private final GetAccountRecoveryRequestUseCase getUseCase;
    private final DownloadAccountRecoveryDocumentUseCase downloadUseCase;
    private final DecideAccountRecoveryRequestUseCase decideUseCase;

    @GetMapping
    public AccountRecoveryRequestPageResponse listAccountRecoveryRequests(
            @RequestParam(required = false) AccountRecoveryStatus status,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return AccountRecoveryRequestPageResponse.from(listUseCase.execute(status, page, size));
    }

    @GetMapping("/{requestId}")
    public AccountRecoveryDetailResponse getAccountRecoveryRequest(@PathVariable UUID requestId,
                                                                   Authentication authentication) {
        return getUseCase.execute(authentication.getName(), StaffRoles.of(authentication), requestId.toString());
    }

    @GetMapping("/{requestId}/documents/{documentType}")
    public ResponseEntity<InputStreamResource> downloadAccountRecoveryDocument(
            @PathVariable UUID requestId, @PathVariable RecoveryDocumentType documentType,
            Authentication authentication) {
        return KycDocumentResponses.file(downloadUseCase.execute(authentication.getName(),
                StaffRoles.of(authentication), requestId.toString(), documentType));
    }

    @PostMapping("/{requestId}/decision")
    public AccountRecoveryRequestResponse decideAccountRecoveryRequest(
            @PathVariable UUID requestId,
            @RequestHeader("Idempotency-Key") UUID idempotencyKey,
            @RequestBody @Valid AccountRecoveryDecisionRequest request,
            @AuthenticationPrincipal String actorId) {
        return decideUseCase.execute(new DecideAccountRecoveryCommand(actorId, idempotencyKey, requestId.toString(),
                request.decision() == AccountRecoveryDecisionRequest.Decision.APPROVE, request.reason()));
    }
}
