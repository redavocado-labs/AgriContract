package com.agricontract.user.infrastructure.web;

import com.agricontract.user.application.usecase.GetOrganizationPartyDetailsUseCase;
import com.agricontract.user.application.dto.PartyDetailsResponse;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.PostMapping;
import jakarta.validation.Valid;
import com.agricontract.user.infrastructure.web.dto.OrganizationAuthorityCheckRequest;
import com.agricontract.user.application.usecase.CheckOrganizationAuthorityUseCase;
import com.agricontract.user.application.dto.OrganizationAuthorityDecision;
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
    private final CheckOrganizationAuthorityUseCase authorityUseCase;
    private final GetOrganizationPartyDetailsUseCase partyDetailsUseCase;

    @GetMapping("/members/{userId}")
    public OrganizationMembershipInternalResponse getOrganizationMembershipInternal(@PathVariable UUID userId) {
        return membershipUseCase.execute(userId.toString());
    }

    @GetMapping("/{organizationId}/party-details")
    public PartyDetailsResponse getOrganizationPartyDetailsInternal(@PathVariable UUID organizationId) {
        return partyDetailsUseCase.execute(organizationId.toString());
    }

    @PostMapping("/authority-checks")
    public OrganizationAuthorityDecision checkOrganizationAuthorityInternal(
            @RequestBody @Valid OrganizationAuthorityCheckRequest request) {
        return authorityUseCase.execute(request.userId().toLowerCase(), request.organizationId().toLowerCase(),
                request.permission());
    }
}
