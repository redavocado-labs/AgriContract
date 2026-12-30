package com.agricontract.user.application.dto;

import com.agricontract.user.domain.model.OrganizationAuthorization;

import java.time.Instant;
import java.util.List;

public record OrganizationAuthorizationResponse(String authorizationId, String memberUserId, List<String> permissions,
                                                String letterNumber, String status, Instant expiresAt,
                                                Instant revokedAt, String revokedBy) {
    public static OrganizationAuthorizationResponse of(OrganizationAuthorization a, Instant now) {
        return new OrganizationAuthorizationResponse(a.getAuthorizationId(), a.getMemberUserId(),
                a.getPermissions().stream().sorted().map(Enum::name).toList(), a.getLetterNumber(),
                a.statusAt(now).name(), a.getExpiresAt(), a.getRevokedAt(),
                a.getRevokedBy() == null ? null : a.getRevokedBy().name());
    }
}
