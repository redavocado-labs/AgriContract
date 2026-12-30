package com.agricontract.user.domain.model;

import com.agricontract.user.domain.model.vo.AuthorizationRevoker;
import com.agricontract.user.domain.model.vo.AuthorizationStatus;
import com.agricontract.user.domain.model.vo.OrganizationPermission;
import lombok.Getter;

import java.time.Instant;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Set;

/**
 * An authorization letter that gives a member SIGN and/or ADMINISTER until its end date (design §10.4). Two different
 * OPERATORs review it. permissions is what the letter still grants: a revocation takes them away, and a letter left
 * with none is REVOKED.
 */
@Getter
public class OrganizationAuthorization {

    private final String authorizationId;
    private final String organizationId;
    private final String memberUserId;
    private final String reviewId;
    private final String documentId;
    private final String letterNumber;
    private final Instant expiresAt;
    private final String submittedByUserId;
    private final Instant submittedAt;
    private Set<OrganizationPermission> permissions;
    private AuthorizationStatus status;
    private Instant revokedAt;
    private AuthorizationRevoker revokedBy;

    private OrganizationAuthorization(String authorizationId, String organizationId, String memberUserId,
                                      String reviewId, String documentId, String letterNumber,
                                      Set<OrganizationPermission> permissions, AuthorizationStatus status,
                                      Instant expiresAt, String submittedByUserId, Instant submittedAt,
                                      Instant revokedAt, AuthorizationRevoker revokedBy) {
        this.authorizationId = Objects.requireNonNull(authorizationId, "authorizationId");
        this.organizationId = Objects.requireNonNull(organizationId, "organizationId");
        this.memberUserId = Objects.requireNonNull(memberUserId, "memberUserId");
        this.reviewId = reviewId;
        this.documentId = documentId;
        this.letterNumber = letterNumber;
        this.permissions = Set.copyOf(permissions);
        this.status = Objects.requireNonNull(status, "status");
        this.expiresAt = Objects.requireNonNull(expiresAt, "expiresAt");
        this.submittedByUserId = Objects.requireNonNull(submittedByUserId, "submittedByUserId");
        this.submittedAt = Objects.requireNonNull(submittedAt, "submittedAt");
        this.revokedAt = revokedAt;
        this.revokedBy = revokedBy;
    }

    /** A letter sent for review; expiresAt is the end of its last day. */
    public static OrganizationAuthorization submit(String authorizationId, String organizationId,
                                                   String memberUserId, String reviewId, String documentId,
                                                   String letterNumber, Set<OrganizationPermission> permissions,
                                                   Instant expiresAt, String submittedByUserId, Instant now) {
        if (permissions == null || permissions.isEmpty() || permissions.contains(OrganizationPermission.TRADE)) {
            throw new IllegalArgumentException("A letter gives SIGN and/or ADMINISTER; TRADE is granted in the app");
        }
        return new OrganizationAuthorization(authorizationId, organizationId, memberUserId,
                Objects.requireNonNull(reviewId, "reviewId"), Objects.requireNonNull(documentId, "documentId"),
                letterNumber == null || letterNumber.isBlank() ? null : letterNumber.trim(), permissions,
                AuthorizationStatus.IN_REVIEW, expiresAt, submittedByUserId, now, null, null);
    }

    /** The letter approved with an organization application; its review and documents hang on the application. */
    public static OrganizationAuthorization ofApplication(String authorizationId, String organizationId,
                                                          String memberUserId,
                                                          Set<OrganizationPermission> permissions,
                                                          Instant expiresAt, Instant now) {
        return new OrganizationAuthorization(authorizationId, organizationId, memberUserId, null, null, null,
                permissions, AuthorizationStatus.ACTIVE, expiresAt, memberUserId, now, null, null);
    }

    public static OrganizationAuthorization reconstitute(String authorizationId, String organizationId,
                                                         String memberUserId, String reviewId, String documentId,
                                                         String letterNumber,
                                                         Set<OrganizationPermission> permissions,
                                                         AuthorizationStatus status, Instant expiresAt,
                                                         String submittedByUserId, Instant submittedAt,
                                                         Instant revokedAt, AuthorizationRevoker revokedBy) {
        return new OrganizationAuthorization(authorizationId, organizationId, memberUserId, reviewId, documentId,
                letterNumber, permissions, status, expiresAt, submittedByUserId, submittedAt, revokedAt, revokedBy);
    }

    public void approved() {
        require(AuthorizationStatus.IN_REVIEW);
        status = AuthorizationStatus.ACTIVE;
    }

    public void rejected() {
        require(AuthorizationStatus.IN_REVIEW);
        status = AuthorizationStatus.REJECTED;
    }

    public void expired() {
        require(AuthorizationStatus.ACTIVE);
        status = AuthorizationStatus.EXPIRED;
    }

    /** Takes these permissions off an ACTIVE letter; false when the letter does not grant any of them. */
    public boolean revoke(Set<OrganizationPermission> revoked, AuthorizationRevoker by, Instant now) {
        require(AuthorizationStatus.ACTIVE);
        Set<OrganizationPermission> left = EnumSet.noneOf(OrganizationPermission.class);
        left.addAll(permissions);
        if (!left.removeAll(revoked)) {
            return false;
        }
        if (left.isEmpty()) {
            // keeps what it granted, for the list
            status = AuthorizationStatus.REVOKED;
            revokedAt = now;
            revokedBy = by;
        } else {
            permissions = Set.copyOf(left);
        }
        return true;
    }

    /** ACTIVE past its end reads as EXPIRED before the job has stored it. */
    public AuthorizationStatus statusAt(Instant now) {
        return status == AuthorizationStatus.ACTIVE && now.isAfter(expiresAt) ? AuthorizationStatus.EXPIRED : status;
    }

    private void require(AuthorizationStatus expected) {
        if (status != expected) {
            throw new IllegalStateException("Authorization " + authorizationId + " is " + status);
        }
    }
}
