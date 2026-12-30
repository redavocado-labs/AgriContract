package com.agricontract.contract.application.dto;

import java.time.Instant;

/**
 * user-service InternalUserInfoResponse (§4.3). A null authorizationExpiresAt means the authorization has no end;
 * lockedUntil is the reputation lock projection. recoveryPending: an account recovery is WAITING or OBJECTED (§14);
 * a body without the field reads as false.
 */
public record UserInfo(
        String userId,
        String organizationName,
        String email,
        String role,
        String verificationStatus,
        Instant authorizationExpiresAt,
        Instant lockedUntil,
        boolean recoveryPending
) {}
