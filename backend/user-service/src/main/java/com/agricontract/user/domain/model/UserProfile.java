package com.agricontract.user.domain.model;

import com.agricontract.user.domain.event.UserRegisteredEvent;
import com.agricontract.user.domain.exception.InvalidVerificationTransitionException;
import com.agricontract.user.domain.exception.KycDocumentConflictException;
import com.agricontract.user.domain.exception.SelfKycDecisionException;
import com.agricontract.user.domain.exception.SelfRoleChangeException;
import com.agricontract.user.domain.model.vo.ContactInfo;
import com.agricontract.user.domain.model.vo.Role;
import com.agricontract.user.domain.model.vo.RoleChangeOutcome;
import com.agricontract.user.domain.model.vo.UserId;
import com.agricontract.user.domain.model.vo.VerificationStatus;
import lombok.Getter;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

// Aggregate Root
// State machine (KYC):
//   PENDING  → VERIFIED   (verify)
//   PENDING  → REJECTED   (reject)
//   REJECTED → PENDING    (resubmit)
// verifiedByActorId / verifiedAt hold the latest decision, whether verify or reject.
@Getter
public class UserProfile {

    private final List<UserRegisteredEvent> domainEvents = new ArrayList<>();
    private UserId userId;
    private String organizationName;
    private Role role;
    private ContactInfo contactInfo;
    private VerificationStatus verificationStatus;
    private Instant authorizationExpiresAt;
    private String verifiedByActorId;
    private Instant verifiedAt;
    private String rejectionReason;
    // Projection of reputation-service lock state; only the lock event consumer may change it.
    private Instant lockedUntil;
    // The address the user proved to own with an emailed code (design §4.4). Only a proven address gets notifications.
    private String verifiedEmail;
    private Instant emailVerifiedAt;

    private UserProfile() {
    }

    public static UserProfile create(UserId userId, String organizationName,
                                     Role role, ContactInfo contactInfo) {
        UserProfile userProfile = new UserProfile();
        userProfile.userId = userId;
        userProfile.organizationName = organizationName;
        userProfile.role = role;
        userProfile.contactInfo = contactInfo;
        userProfile.verificationStatus = VerificationStatus.PENDING;
        userProfile.domainEvents.add(UserRegisteredEvent.of(
                userId.value(),
                contactInfo.email(),
                role
        ));
        return userProfile;
    }

    public static UserProfile reconstitute(UserId userId, String organizationName,
                                           Role role, ContactInfo contactInfo,
                                           VerificationStatus verificationStatus,
                                           Instant authorizationExpiresAt,
                                           String verifiedByActorId,
                                           Instant verifiedAt,
                                           String rejectionReason,
                                           Instant lockedUntil,
                                           String verifiedEmail,
                                           Instant emailVerifiedAt) {
        UserProfile userProfile = new UserProfile();
        userProfile.userId = userId;
        userProfile.organizationName = organizationName;
        userProfile.role = role;
        userProfile.contactInfo = contactInfo;
        userProfile.verificationStatus = verificationStatus;
        userProfile.authorizationExpiresAt = authorizationExpiresAt;
        userProfile.verifiedByActorId = verifiedByActorId;
        userProfile.verifiedAt = verifiedAt;
        userProfile.rejectionReason = rejectionReason;
        userProfile.lockedUntil = lockedUntil;
        userProfile.verifiedEmail = verifiedEmail;
        userProfile.emailVerifiedAt = emailVerifiedAt;
        return userProfile;
    }

    public List<UserRegisteredEvent> pullDomainEvents() {
        List<UserRegisteredEvent> events = new ArrayList<>(this.domainEvents);
        this.domainEvents.clear();
        return events;
    }

    // authorizationExpiresAt == null means the source document has no expiry. readyBusinessLicense: the profile has
    // at least one scanned READY BUSINESS_LICENSE (uploadMyKycDocument, #748); without it the profile cannot be
    // verified. Checked after the state and the actor, so their errors keep precedence. D45: a profile whose email is
    // not verified cannot be decided (409), checked right after the actor.
    public void verify(String actorId, Instant decidedAt, Instant authorizationExpiresAt,
                       boolean readyBusinessLicense) {
        if (this.verificationStatus != VerificationStatus.PENDING) {
            throw new InvalidVerificationTransitionException("verify", this.verificationStatus);
        }
        requireDecision(actorId, decidedAt);
        requireEmailVerified("verify");
        if (!readyBusinessLicense) {
            throw new KycDocumentConflictException(KycDocumentConflictException.DOCUMENTS_MISSING,
                    "At least one READY BUSINESS_LICENSE is required before the profile can be verified");
        }
        if (authorizationExpiresAt != null && !authorizationExpiresAt.isAfter(decidedAt)) {
            throw new IllegalArgumentException("authorizationExpiresAt must be after the decision time");
        }
        this.verificationStatus = VerificationStatus.VERIFIED;
        this.verifiedByActorId = actorId;
        this.verifiedAt = decidedAt;
        this.authorizationExpiresAt = authorizationExpiresAt;
        this.rejectionReason = null;
    }

    public void reject(String actorId, Instant decidedAt, String reason) {
        if (this.verificationStatus != VerificationStatus.PENDING) {
            throw new InvalidVerificationTransitionException("reject", this.verificationStatus);
        }
        requireDecision(actorId, decidedAt);
        requireEmailVerified("reject");
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("Rejection reason must not be blank");
        }
        this.verificationStatus = VerificationStatus.REJECTED;
        this.verifiedByActorId = actorId;
        this.verifiedAt = decidedAt;
        this.rejectionReason = reason.trim();
    }

    // Keeps verifiedByActorId / verifiedAt as the latest decision history. Like verify, a profile goes back to the
    // queue only with a READY BUSINESS_LICENSE (resubmitMyKyc, #748).
    public void resubmit(boolean readyBusinessLicense) {
        if (this.verificationStatus != VerificationStatus.REJECTED) {
            throw new InvalidVerificationTransitionException("resubmit", this.verificationStatus);
        }
        if (!readyBusinessLicense) {
            throw new KycDocumentConflictException(KycDocumentConflictException.DOCUMENTS_MISSING,
                    "Upload a BUSINESS_LICENSE and wait for its scan before resubmitting");
        }
        this.verificationStatus = VerificationStatus.PENDING;
        this.rejectionReason = null;
    }

    // One role per account. A direct OPERATOR <-> ARBITRATOR move would let one person propose and then approve
    // the same maker-checker action, so it is refused: the role stays and the outcome reports it, because the refusal
    // is audited rather than only reported (#261). An actor never changes its own role, even to the role it already
    // holds (checked before the no-op); that and invalid input are caller errors and still throw.
    public RoleChangeOutcome assignRole(String actorId, Role newRole) {
        if (actorId == null || actorId.isBlank()) {
            throw new IllegalArgumentException("Role change actor must not be blank");
        }
        if (actorId.equals(this.userId.value())) {
            throw new SelfRoleChangeException(actorId);
        }
        if (newRole == null) {
            throw new IllegalArgumentException("Role must not be null");
        }
        if (newRole == this.role) {
            return RoleChangeOutcome.NO_CHANGE;
        }
        if (newRole.isSeparatedFrom(this.role)) {
            return RoleChangeOutcome.REJECTED_ROLE_SEPARATION;
        }
        this.role = newRole;
        return RoleChangeOutcome.APPLIED;
    }

    public void updateContactInfo(ContactInfo newInfo) {
        if (newInfo == null) {
            return;
        }
        // A new address is not proven yet: the old proof does not carry over.
        if (!sameAddress(this.contactInfo.email(), newInfo.email())) {
            this.verifiedEmail = null;
            this.emailVerifiedAt = null;
        }
        this.contactInfo = newInfo;
    }

    // True only while the proven address is still the contact address.
    public boolean isEmailVerified() {
        return verifiedEmail != null && sameAddress(verifiedEmail, contactInfo.email());
    }

    // The contact address once proven, else null. Every notification recipient must come from here.
    public String verifiedContactEmail() {
        return isEmailVerified() ? contactInfo.email() : null;
    }

    // codeSentTo: the address the confirmed code went to; it must still be the contact address.
    public void markEmailVerified(String codeSentTo, Instant verifiedAt) {
        if (verifiedAt == null) {
            throw new IllegalArgumentException("Email verification time must not be null");
        }
        if (!sameAddress(codeSentTo, contactInfo.email())) {
            throw new IllegalArgumentException("The code was sent to an address that is no longer the contact email");
        }
        this.verifiedEmail = contactInfo.email();
        this.emailVerifiedAt = verifiedAt;
    }

    // Addresses compare case-insensitively, like the unique key on user_profiles.verified_email under MySQL collation.
    private static boolean sameAddress(String a, String b) {
        return a != null && a.equalsIgnoreCase(b);
    }

    private void requireEmailVerified(String action) {
        if (!isEmailVerified()) {
            throw InvalidVerificationTransitionException.emailNotVerified(action);
        }
    }

    private void requireDecision(String actorId, Instant decidedAt) {
        if (actorId == null || actorId.isBlank()) {
            throw new IllegalArgumentException("Decision actor must not be blank");
        }
        if (decidedAt == null) {
            throw new IllegalArgumentException("Decision time must not be null");
        }
        if (actorId.equals(this.userId.value())) {
            throw new SelfKycDecisionException(actorId);
        }
    }
}
