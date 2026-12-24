package com.agricontract.user.infrastructure.web;

import com.agricontract.user.application.dto.OrganizationMembershipInternalResponse;
import com.agricontract.user.application.usecase.GetOrganizationMembershipInternalUseCase;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

// Service-to-service only, like InternalUserController: X-Internal-Secret, never routed by the gateway.
@RestController
@RequestMapping("/internal/v1/organizations")
@RequiredArgsConstructor
public class InternalOrganizationController {

    private final GetOrganizationMembershipInternalUseCase membershipUseCase;

    @GetMapping("/members/{userId}")
    public OrganizationMembershipInternalResponse getOrganizationMembershipInternal(@PathVariable UUID userId) {
        return membershipUseCase.execute(userId.toString());
    }
}
