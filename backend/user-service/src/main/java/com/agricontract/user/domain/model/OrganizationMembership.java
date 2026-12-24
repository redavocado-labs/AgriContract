package com.agricontract.user.domain.model;

import com.agricontract.user.domain.model.vo.OrganizationReviewKind;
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
 * the approved letter; SIGN and ADMINISTER end at authorizationExpiresAt. An emergency suspension (§10.5) leaves no permission in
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
    // The review the emergency suspension was made on; a REPRESENTATIVE_CHANGE ends it when it is decided (§10.5).
    private String suspensionReviewId;
    private OrganizationReviewKind suspensionReviewKind;

    private OrganizationMembership(String organizationId, String userId, boolean legalRepresentative,
                                   Set<OrganizationPermission> permissions, Instant authorizationExpiresAt,
                                   Instant joinedAt, MembershipStatus status, Instant suspendedAt,
                                   String suspensionReason, String suspensionReviewId,
                                   OrganizationReviewKind suspensionReviewKind) {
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
        this.suspensionReviewId = suspensionReviewId;
        this.suspensionReviewKind = suspensionReviewKind;
    }

    public static OrganizationMembership legalRepresentative(String organizationId, String userId, Instant at) {
        return new OrganizationMembership(organizationId, userId, true, Set.of(), null, at, MembershipStatus.ACTIVE,
                null, null, null, null);
    }

    public static OrganizationMembership authorized(String organizationId, String userId,
                                                    Set<OrganizationPermission> permissions, Instant expiresAt,
                                                    Instant at) {
        return new OrganizationMembership(organizationId, userId, false, permissions,
                Objects.requireNonNull(expiresAt, "expiresAt"), at, MembershipStatus.ACTIVE, null, null, null,
                null);
    }

    public static OrganizationMembership reconstitute(String organizationId, String userId,
                                                      boolean legalRepresentative,
                                                      Set<OrganizationPermission> permissions,
                                                      Instant authorizationExpiresAt, Instant joinedAt,
                                                      MembershipStatus status, Instant suspendedAt,
                                                      String suspensionReason, String suspensionReviewId,
                                                      OrganizationReviewKind suspensionReviewKind) {
        return new OrganizationMembership(organizationId, userId, legalRepresentative, permissions,
                authorizationExpiresAt, joinedAt, status, suspendedAt, suspensionReason, suspensionReviewId,
                suspensionReviewKind);
    }

    /**
     * What the member may do at {@code now}; the server checks again on every action (design §10.3). A suspension
     * leaves nothing. After the letter's end (D132, §10.2/§10.4) SIGN and ADMINISTER, which the letter granted, stop;
     * TRADE is not granted by a letter and stays.
     */
    public Set<OrganizationPermission> permissionsInEffect(Instant now) {
        if (status != MembershipStatus.ACTIVE) {
            return EnumSet.noneOf(OrganizationPermission.class);
        }
        Set<OrganizationPermission> held = getPermissions();
        if (authorizationExpiresAt != null && now.isAfter(authorizationExpiresAt)) {
            held.retainAll(EnumSet.of(OrganizationPermission.TRADE));
        }
        return held;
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

    /**
     * Emergency suspension (design §10.5) on a review. A verified REPRESENTATIVE_REQUEST takes over a suspension made
     * on a REPRESENTATIVE_CHANGE, so the decision of the change no longer ends it; suspendedAt keeps the first
     * suspension's time. Every other suspension of a suspended member is a no-op.
     *
     * @return false when nothing changed
     */
    public boolean suspend(String reason, String reviewId, OrganizationReviewKind reviewKind, Instant at) {
        Objects.requireNonNull(reason, "reason");
        Objects.requireNonNull(reviewId, "reviewId");
        Objects.requireNonNull(reviewKind, "reviewKind");
        Objects.requireNonNull(at, "at");
        boolean takesOver = suspensionReviewKind == OrganizationReviewKind.REPRESENTATIVE_CHANGE
                && reviewKind == OrganizationReviewKind.REPRESENTATIVE_REQUEST;
        if (isSuspended() && !takesOver) {
            return false;
        }
        if (!isSuspended()) {
            status = MembershipStatus.SUSPENDED;
            suspendedAt = at;
        }
        suspensionReason = reason;
        suspensionReviewId = reviewId;
        suspensionReviewKind = reviewKind;
        return true;
    }

    /** The change of representative the suspension waited for was decided: the member is ACTIVE again (§10.5). */
    public void endSuspension() {
        status = MembershipStatus.ACTIVE;
        suspendedAt = null;
        suspensionReason = null;
        suspensionReviewId = null;
        suspensionReviewKind = null;
    }

    public boolean isSuspended() {
        return status == MembershipStatus.SUSPENDED;
    }
}
