package com.agricontract.user.infrastructure.web;

import com.agricontract.user.application.dto.ConsentRecordResponse;
import com.agricontract.user.application.dto.ConsentStateResponse;
import com.agricontract.user.application.dto.ConsentStatementResponse;
import com.agricontract.user.application.dto.PageResult;
import com.agricontract.user.application.dto.SetConsentCommand;
import com.agricontract.user.application.usecase.GetConsentStatementUseCase;
import com.agricontract.user.application.usecase.ListMyConsentsUseCase;
import com.agricontract.user.application.usecase.SetConsentUseCase;
import com.agricontract.user.infrastructure.web.dto.ConsentChangeRequest;
import com.agricontract.user.infrastructure.web.dto.ConsentCodeParam;
import com.agricontract.user.infrastructure.web.dto.ConsentQueryRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

// The consent ledger of the caller and their organization (#851, design §12). The wording is public.
@RestController
@RequestMapping("/api/v1/consents")
@RequiredArgsConstructor
public class ConsentController {

    private final GetConsentStatementUseCase getStatement;
    private final ListMyConsentsUseCase listMyConsents;
    private final SetConsentUseCase setConsent;

    @GetMapping("/statements/{code}")
    public ConsentStatementResponse getConsentStatement(@PathVariable String code) {
        return getStatement.execute(code);
    }

    @GetMapping
    public List<ConsentStateResponse> listMyConsents(@AuthenticationPrincipal String userId,
                                                     @ModelAttribute @Valid ConsentQueryRequest q) {
        return listMyConsents.current(userId, ConsentCodeParam.toDomain(q.getCode()), q.getScopeId());
    }

    @GetMapping("/history")
    public PageResult<ConsentRecordResponse> listMyConsentHistory(@AuthenticationPrincipal String userId,
                                                                  @ModelAttribute @Valid ConsentQueryRequest q) {
        return listMyConsents.history(userId, ConsentCodeParam.toDomain(q.getCode()), q.getScopeId(), q.getPage(),
                q.getSize());
    }

    @PutMapping
    public ConsentStateResponse setConsent(@AuthenticationPrincipal String userId,
                                           @RequestHeader("Idempotency-Key") UUID idempotencyKey,
                                           @RequestBody @Valid ConsentChangeRequest request) {
        return setConsent.execute(new SetConsentCommand(userId, idempotencyKey, request.code().toDomain(),
                request.scopeType().toDomain(), request.scopeId(), request.granted(), request.statementVersion(),
                request.presentedStatementHash()));
    }
}
