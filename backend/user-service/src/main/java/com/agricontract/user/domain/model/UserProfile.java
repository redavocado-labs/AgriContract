package com.agricontract.user.domain.model;

import com.agricontract.user.domain.exception.InvalidVerificationTransitionException;
import com.agricontract.user.domain.exception.KycDocumentConflictException;
import com.agricontract.user.domain.exception.NotAnInspectorException;
import com.agricontract.user.domain.exception.PhoneVerificationConflictException;
import com.agricontract.user.domain.exception.SelfKycDecisionException;
import com.agricontract.user.domain.exception.SelfStaffLockException;
import com.agricontract.user.domain.model.vo.ContactInfo;
import com.agricontract.user.domain.model.vo.ProfileDetails;
import com.agricontract.user.domain.model.vo.Role;
import com.agricontract.user.domain.model.vo.UserId;
import com.agricontract.user.domain.model.vo.VerificationStatus;
import lombok.Getter;

import java.time.Instant;
import java.util.Objects;

// Aggregate Root
// State machine (KYC):
//   PENDING  → VERIFIED   (verify)
//   PENDING  → REJECTED   (reject)
//   REJECTED → PENDING    (resubmit)
// verifiedByActorId / verifiedAt hold the latest decision, whether verify or reject.
@Getter
public class UserProfile {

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
    // Staff accounts only (design §13, D141): set while an ADMIN has the account locked. Independent of lockedUntil,
    // which is the reputation lock of a trading account.
    private Instant staffLockedAt;
    // INSPECTOR only (design §13, D141): when an OPERATOR last entered the licence expiry. Null = never entered, so the
    // inspector is not assignable yet; authorizationExpiresAt alone cannot say it, since null there means no expiry.
    private Instant inspectorLicenceRecordedAt;
    // Null for a profile not yet stored.
    private Instant createdAt;
    private ProfileDetails details = ProfileDetails.NONE;
    // When the profile entered the KYC queue: registration, or the last resubmission. Null until stored.
    private Instant kycSubmittedAt;

    // The phone proven with an SMS code (design §14, D141): one account per phone, no self-service change.
    private String verifiedPhone;
    private Instant phoneVerifiedAt;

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
        return userProfile;
    }

    /** What a new account declares about itself at registration (#911). */
    public UserProfile withDetails(ProfileDetails declared) {
        this.details = declared;
        return this;
    }

    // A staff account created by an ADMIN (design §13): no KYC, so the profile is VERIFIED at once by that ADMIN, and
    // the email is proven because Keycloak sends the set-password link there. displayName is kept as the profile name
    // (organizationName), as for the seeded staff. The role is fixed for the account's life.
    public static UserProfile createStaff(UserId userId, String displayName, Role role, String email,
                                          String actorId, Instant createdAt) {
        if (role == null || !role.isStaff()) {
            throw new IllegalArgumentException("A staff account needs a staff role, not " + role);
        }
        if (displayName == null || displayName.isBlank()) {
            throw new IllegalArgumentException("Display name must not be blank");
        }
        if (actorId == null || actorId.isBlank() || createdAt == null) {
            throw new IllegalArgumentException("Staff account creator and time are required");
        }
        UserProfile userProfile = new UserProfile();
        userProfile.userId = userId;
        userProfile.organizationName = displayName.trim();
        userProfile.role = role;
        userProfile.contactInfo = new ContactInfo(email, null, null);
        userProfile.verificationStatus = VerificationStatus.VERIFIED;
        userProfile.verifiedByActorId = actorId;
        userProfile.verifiedAt = createdAt;
        userProfile.verifiedEmail = email;
        userProfile.emailVerifiedAt = createdAt;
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
        return reconstitute(userId, organizationName, role, contactInfo, verificationStatus, authorizationExpiresAt,
                verifiedByActorId, verifiedAt, rejectionReason, lockedUntil, verifiedEmail, emailVerifiedAt,
                null, null);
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
                                           Instant emailVerifiedAt,
                                           Instant staffLockedAt,
                                           Instant createdAt) {
        return reconstitute(userId, organizationName, role, contactInfo, verificationStatus, authorizationExpiresAt,
                verifiedByActorId, verifiedAt, rejectionReason, lockedUntil, verifiedEmail, emailVerifiedAt,
                staffLockedAt, null, createdAt);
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
                                           Instant emailVerifiedAt,
                                           Instant staffLockedAt,
                                           Instant inspectorLicenceRecordedAt,
                                           Instant createdAt) {
        return reconstitute(userId, organizationName, role, contactInfo, verificationStatus, authorizationExpiresAt,
                verifiedByActorId, verifiedAt, rejectionReason, lockedUntil, verifiedEmail, emailVerifiedAt,
                staffLockedAt, inspectorLicenceRecordedAt, createdAt, ProfileDetails.NONE, createdAt, null, null);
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
                                           Instant emailVerifiedAt,
                                           Instant staffLockedAt,
                                           Instant inspectorLicenceRecordedAt,
                                           Instant createdAt,
                                           ProfileDetails details,
                                           Instant kycSubmittedAt,
                                           String verifiedPhone,
                                           Instant phoneVerifiedAt) {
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
        userProfile.staffLockedAt = staffLockedAt;
        userProfile.inspectorLicenceRecordedAt = inspectorLicenceRecordedAt;
        userProfile.createdAt = createdAt;
        userProfile.details = details;
        userProfile.kycSubmittedAt = kycSubmittedAt;
        userProfile.verifiedPhone = verifiedPhone;
        userProfile.phoneVerifiedAt = phoneVerifiedAt;
        return userProfile;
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
    // queue only with a READY BUSINESS_LICENSE (resubmitMyKyc, #748), behind the profiles already waiting.
    public void resubmit(boolean readyBusinessLicense, Instant at) {
        if (this.verificationStatus != VerificationStatus.REJECTED) {
            throw new InvalidVerificationTransitionException("resubmit", this.verificationStatus);
        }
        if (!readyBusinessLicense) {
            throw new KycDocumentConflictException(KycDocumentConflictException.DOCUMENTS_MISSING,
                    "Upload a BUSINESS_LICENSE and wait for its scan before resubmitting");
        }
        this.verificationStatus = VerificationStatus.PENDING;
        this.rejectionReason = null;
        this.kycSubmittedAt = at;
    }

    // ADMIN locks a staff account (design §13). Returns false when it is already locked (a no-op). No one locks their
    // own account. The last-active-ADMIN rule needs the other accounts, so the use case checks it.
    public boolean lockStaff(String actorId, Instant lockedAt) {
        requireStaff();
        if (actorId == null || actorId.isBlank() || lockedAt == null) {
            throw new IllegalArgumentException("Lock actor and time are required");
        }
        if (actorId.equals(this.userId.value())) {
            throw new SelfStaffLockException(actorId);
        }
        if (this.staffLockedAt != null) {
            return false;
        }
        this.staffLockedAt = lockedAt;
        return true;
    }

    // Returns false when the account is not locked (a no-op). Restores nothing the lock cancelled elsewhere.
    public boolean unlockStaff() {
        requireStaff();
        if (this.staffLockedAt == null) {
            return false;
        }
        this.staffLockedAt = null;
        return true;
    }

    public boolean isStaffLocked() {
        return staffLockedAt != null;
    }

    /**
     * OPERATOR enters the INSPECTOR licence expiry from the licence (design §13, D141): a value, or null for a licence
     * with no expiry. A value must be after now. Returns true when it shortens a licence already entered (earlier than
     * the stored expiry, or the stored one had none); a shortening needs a reason, which the event carries
     * (LICENCE_SHORTENED). The first entry is never a shortening: the inspector was not assignable before it.
     */
    public boolean setInspectorLicence(Instant expiresAt, String reason, Instant now) {
        if (this.role != Role.INSPECTOR) {
            throw new NotAnInspectorException(this.userId.value());
        }
        if (now == null) {
            throw new IllegalArgumentException("Licence entry time is required");
        }
        if (expiresAt != null && !expiresAt.isAfter(now)) {
            throw new IllegalArgumentException("authorizationExpiresAt must be after now");
        }
        boolean shortened = this.inspectorLicenceRecordedAt != null && expiresAt != null
                && (this.authorizationExpiresAt == null || expiresAt.isBefore(this.authorizationExpiresAt));
        if (shortened && (reason == null || reason.isBlank())) {
            throw new IllegalArgumentException("A reason is required to shorten the licence");
        }
        this.authorizationExpiresAt = expiresAt;
        this.inspectorLicenceRecordedAt = now;
        return shortened;
    }

    public boolean isInspectorLicenceRecorded() {
        return inspectorLicenceRecordedAt != null;
    }

    private void requireStaff() {
        if (!this.role.isStaff()) {
            throw new IllegalStateException("Not a staff account: " + this.userId.value());
        }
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

    /**
     * updateMyProfile (#911): the owner's own edits, null = unchanged. Needs no new KYC review. A verified phone cannot
     * change here (D141); sending the same number is no change.
     */
    public void edit(String phone, String address, String province, String about) {
        if (phone != null && isPhoneVerified()) {
            if (!Objects.equals(comparable(phone), comparable(verifiedPhone))) {
                throw phoneAlreadyVerified();
            }
            phone = null;
        }
        this.contactInfo = new ContactInfo(contactInfo.email(),
                phone == null ? contactInfo.phone() : phone.trim(),
                address == null ? contactInfo.address() : address.trim());
        if (province != null) {
            this.details = details.withProvince(province);
        }
        if (about != null) {
            this.details = details.withAbout(about);
        }
    }

    /** The person (D132), or the name the account registered with while no person name was given. */
    public String displayName() {
        return details.fullName() == null ? organizationName : details.fullName();
    }

    /** The phone's digits with +84 as 0, to compare free-text phones; null when there is none. */
    public String comparablePhone() {
        return comparable(contactInfo.phone());
    }

    private static String comparable(String phone) {
        String digits = phone == null ? "" : phone.replaceAll("[^0-9]", "");
        return digits.isEmpty() ? null : digits.replaceFirst("^84", "0");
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

    public boolean isPhoneVerified() {
        return verifiedPhone != null;
    }

    // phone: the number a confirmed SMS code went to. It also becomes the contact phone. Set once: an account changes
    // its verified phone only through the document recovery flow (D141), never here.
    public void markPhoneVerified(String phone, Instant verifiedAt) {
        if (phone == null || phone.isBlank() || verifiedAt == null) {
            throw new IllegalArgumentException("Verified phone and time must not be null");
        }
        if (isPhoneVerified()) {
            throw phoneAlreadyVerified();
        }
        this.verifiedPhone = phone;
        this.phoneVerifiedAt = verifiedAt;
        this.contactInfo = new ContactInfo(contactInfo.email(), phone, contactInfo.address());
    }

    private static PhoneVerificationConflictException phoneAlreadyVerified() {
        return new PhoneVerificationConflictException(PhoneVerificationConflictException.ALREADY_VERIFIED,
                "the phone is already verified; it changes only through account recovery");
    }

    // Account recovery (design §14): the new address counts as proven, by the code sent to it or by the papers.
    public void replaceEmail(String newEmail, Instant at) {
        this.contactInfo = new ContactInfo(newEmail, contactInfo.phone(), contactInfo.address());
        markEmailVerified(newEmail, at);
    }

    // Recovery by papers, the only way a verified phone changes (D141).
    public void replaceContacts(String newEmail, String newPhone, Instant at) {
        replaceEmail(newEmail, at);
        this.verifiedPhone = null;
        markPhoneVerified(newPhone, at);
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
