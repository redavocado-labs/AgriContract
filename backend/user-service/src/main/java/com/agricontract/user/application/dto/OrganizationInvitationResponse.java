package com.agricontract.user.application.dto;

import com.agricontract.user.domain.model.OrganizationInvitation;

import java.time.Instant;
import java.util.List;

public record OrganizationInvitationResponse(String invitationId, String organizationId, String organizationName,
                                             String email, List<String> permissions, String status,
                                             Instant expiresAt) {
    public static OrganizationInvitationResponse of(OrganizationInvitation i, String organizationName, Instant now) {
        return new OrganizationInvitationResponse(i.getInvitationId(), i.getOrganizationId(), organizationName,
                i.getEmail(), i.getPermissions().stream().sorted().map(Enum::name).toList(),
                i.statusAt(now).name(), i.getExpiresAt());
    }
}
