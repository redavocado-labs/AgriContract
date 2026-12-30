package com.agricontract.user.domain.model;

import com.agricontract.user.domain.exception.OrganizationMembershipConflictException;
import com.agricontract.user.domain.model.vo.InvitationStatus;
import com.agricontract.user.domain.model.vo.OrganizationPermission;
import lombok.Getter;

import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/**
 * An invitation to join an organization (design §10.6), bound to the invited address and valid 7 days. It gives TRADE,
 * and ADMINISTER only when the legal representative invites; never SIGN.
 */
@Getter
public class OrganizationInvitation {

    public static final Duration VALIDITY = Duration.ofDays(7);

    private final String invitationId;
    private final String organizationId;
    private final String email;
    private final Set<OrganizationPermission> permissions;
    private final String invitedByUserId;
    private final Instant createdAt;
    private final Instant expiresAt;
    private InvitationStatus status;
    private Instant decidedAt;

    private OrganizationInvitation(String invitationId, String organizationId, String email,
                                   Set<OrganizationPermission> permissions, String invitedByUserId,
                                   Instant createdAt, Instant expiresAt, InvitationStatus status,
                                   Instant decidedAt) {
        this.invitationId = Objects.requireNonNull(invitationId, "invitationId");
        this.organizationId = Objects.requireNonNull(organizationId, "organizationId");
        this.email = Objects.requireNonNull(email, "email");
        this.permissions = Set.copyOf(permissions);
        this.invitedByUserId = Objects.requireNonNull(invitedByUserId, "invitedByUserId");
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
        this.expiresAt = Objects.requireNonNull(expiresAt, "expiresAt");
        this.status = Objects.requireNonNull(status, "status");
        this.decidedAt = decidedAt;
    }

    public static OrganizationInvitation create(String invitationId, String organizationId, String email,
                                                Set<OrganizationPermission> permissions, String invitedByUserId,
                                                Instant now) {
        if (permissions == null || permissions.isEmpty() || permissions.contains(OrganizationPermission.SIGN)) {
            throw new IllegalArgumentException("An invitation gives TRADE and/or ADMINISTER; SIGN needs a letter");
        }
        return new OrganizationInvitation(invitationId, organizationId, normalize(email), permissions,
                invitedByUserId, now, now.plus(VALIDITY), InvitationStatus.PENDING, null);
    }

    public static OrganizationInvitation reconstitute(String invitationId, String organizationId, String email,
                                                      Set<OrganizationPermission> permissions,
                                                      String invitedByUserId, Instant createdAt, Instant expiresAt,
                                                      InvitationStatus status, Instant decidedAt) {
        return new OrganizationInvitation(invitationId, organizationId, email, permissions, invitedByUserId,
                createdAt, expiresAt, status, decidedAt);
    }

    /** Addresses compare case-insensitively, like UserProfile's. */
    public static String normalize(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    public InvitationStatus statusAt(Instant now) {
        return status == InvitationStatus.PENDING && !now.isBefore(expiresAt) ? InvitationStatus.EXPIRED : status;
    }

    public void accept(Instant now) {
        decide(InvitationStatus.ACCEPTED, now);
    }

    public void decline(Instant now) {
        decide(InvitationStatus.DECLINED, now);
    }

    public void cancel(Instant now) {
        decide(InvitationStatus.CANCELLED, now);
    }

    private void decide(InvitationStatus next, Instant now) {
        InvitationStatus current = statusAt(now);
        if (current != InvitationStatus.PENDING) {
            throw new OrganizationMembershipConflictException(OrganizationMembershipConflictException.INVITATION,
                    "The invitation is " + current);
        }
        status = next;
        decidedAt = now;
    }
}
