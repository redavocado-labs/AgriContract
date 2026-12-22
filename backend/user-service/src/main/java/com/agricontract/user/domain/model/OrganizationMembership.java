package com.agricontract.user.domain.model;

import com.agricontract.user.domain.model.vo.MembershipStatus;
import com.agricontract.user.domain.model.vo.OrganizationPermission;
import lombok.Getter;

import java.time.Instant;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;

/**
 * An account's place in its organization (design §10.2). v1: one organization per account, so userId is unique.
 * The legal representative holds every permission and has no expiry; an authorized member's permissions come from
 * the approved letter and end at authorizationExpiresAt. An emergency suspension (§10.5) leaves no permission in
 * effect. Invitations, TRADE grants by an ADMINISTER member, revocation and leaving are #837.
 */
@Getter
public class OrganizationMembership {

    private final String organizationId;
    private final String userId;
    private boolean legalRepresentative;
    private Set<OrganizationPermission> permissions;
    private Instant authorizationExpiresAt;
    private final Instant joinedAt;
    private MembershipStatus status;
    private Instant suspendedAt;
    private String suspensionReason;

    private OrganizationMembership(String organizationId, String userId, boolean legalRepresentative,
                                   Set<OrganizationPermission> permissions, Instant authorizationExpiresAt,
                                   Instant joinedAt, MembershipStatus status, Instant suspendedAt,
                                   String suspensionReason) {
        this.organizationId = Objects.requireNonNull(organizationId, "organizationId");
        this.userId = Objects.requireNonNull(userId, "userId");
        this.legalRepresentative = legalRepresentative;
        this.permissions = legalRepresentative ? EnumSet.allOf(OrganizationPermission.class)
                : permissions.isEmpty() ? EnumSet.noneOf(OrganizationPermission.class) : EnumSet.copyOf(permissions);
        this.authorizationExpiresAt = legalRepresentative ? null : authorizationExpiresAt;
        this.joinedAt = Objects.requireNonNull(joinedAt, "joinedAt");
        this.status = Objects.requireNonNull(status, "status");
        this.suspendedAt = suspendedAt;
        this.suspensionReason = suspensionReason;
    }

    public static OrganizationMembership legalRepresentative(String organizationId, String userId, Instant at) {
        return new OrganizationMembership(organizationId, userId, true, Set.of(), null, at, MembershipStatus.ACTIVE,
                null, null);
    }

    public static OrganizationMembership authorized(String organizationId, String userId,
                                                    Set<OrganizationPermission> permissions, Instant expiresAt,
                                                    Instant at) {
        return new OrganizationMembership(organizationId, userId, false, permissions,
                Objects.requireNonNull(expiresAt, "expiresAt"), at, MembershipStatus.ACTIVE, null, null);
    }

    public static OrganizationMembership reconstitute(String organizationId, String userId,
                                                      boolean legalRepresentative,
                                                      Set<OrganizationPermission> permissions,
                                                      Instant authorizationExpiresAt, Instant joinedAt,
                                                      MembershipStatus status, Instant suspendedAt,
                                                      String suspensionReason) {
        return new OrganizationMembership(organizationId, userId, legalRepresentative, permissions,
                authorizationExpiresAt, joinedAt, status, suspendedAt, suspensionReason);
    }

    /** What the member may do at {@code now}; the server checks again on every action (design §10.3). */
    public Set<OrganizationPermission> permissionsInEffect(Instant now) {
        if (status != MembershipStatus.ACTIVE) {
            return EnumSet.noneOf(OrganizationPermission.class);
        }
        if (authorizationExpiresAt != null && !now.isBefore(authorizationExpiresAt)) {
            return EnumSet.noneOf(OrganizationPermission.class);
        }
        return getPermissions();
    }

    public Set<OrganizationPermission> getPermissions() {
        return permissions.isEmpty() ? EnumSet.noneOf(OrganizationPermission.class) : EnumSet.copyOf(permissions);
    }

    /** Approved change of representative: this member is the new root member (design §10.5). */
    public void becomeLegalRepresentative() {
        legalRepresentative = true;
        permissions = EnumSet.allOf(OrganizationPermission.class);
        authorizationExpiresAt = null;
    }

    /**
     * Approved change of representative: the previous representative loses the root position and every permission it
     * carried; an ADMINISTER member grants TRADE again if wanted (#837), SIGN and ADMINISTER need a letter.
     */
    public void loseLegalRepresentative() {
        legalRepresentative = false;
        permissions = EnumSet.noneOf(OrganizationPermission.class);
        authorizationExpiresAt = null;
    }

    /** @return false when already suspended */
    public boolean suspend(String reason, Instant at) {
        if (status == MembershipStatus.SUSPENDED) {
            return false;
        }
        status = MembershipStatus.SUSPENDED;
        suspendedAt = Objects.requireNonNull(at, "at");
        suspensionReason = Objects.requireNonNull(reason, "reason");
        return true;
    }
}
