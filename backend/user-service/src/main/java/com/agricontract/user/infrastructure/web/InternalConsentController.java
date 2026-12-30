package com.agricontract.user.infrastructure.web;

import com.agricontract.user.application.dto.ConsentStateResponse;
import com.agricontract.user.application.usecase.CheckConsentsUseCase;
import com.agricontract.user.infrastructure.web.dto.ConsentChecksRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

// Service-to-service only, like InternalUserController: X-Internal-Secret, never routed by the gateway.
@RestController
@RequiredArgsConstructor
public class InternalConsentController {

    private final CheckConsentsUseCase checkConsents;

    @PostMapping("/internal/v1/consents/checks")
    public List<ConsentStateResponse> checkConsentInternal(@RequestBody @Valid ConsentChecksRequest request) {
        return checkConsents.execute(request.checks().stream().map(ConsentChecksRequest.Check::toQuery).toList());
    }
}
