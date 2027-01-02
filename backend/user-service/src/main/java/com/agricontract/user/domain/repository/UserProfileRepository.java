package com.agricontract.user.domain.repository;

import java.util.Map;
import java.util.Collection;
import com.agricontract.user.domain.model.UserProfile;
import com.agricontract.user.domain.model.vo.Role;
import com.agricontract.user.domain.model.vo.UserId;
import com.agricontract.user.domain.model.vo.VerificationStatus;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface UserProfileRepository {
    // INSPECTOR, VERIFIED, licence not expired at now, not locked by an ADMIN (design §4.3, §13).
    List<UserProfile> findEligibleInspectors(Instant now);

    // Locks every ADMIN row until the caller's transaction ends and returns them, so the last-active-ADMIN check and
    // the lock it guards cannot interleave with another lock. Caller's transaction.
    List<UserProfile> findAdminsForUpdate();

    // Accounts of this role that no ADMIN has locked, ordered by userId.
    List<UserProfile> findUnlockedByRole(Role role);

    // Unlocked INSPECTORs whose recorded licence expires after `after` and no later than `until` (design §13 reminders).
    List<UserProfile> findInspectorLicencesExpiring(Instant after, Instant until);

    // True when any profile has this address as contact or proven email (case-insensitive).
    boolean existsByEmail(String email);

    // nameContains: part of organizationName, null for no name filter; role: null for every role. Ordered by
    // organizationName, then userId. page is zero-based.
    PageSlice<UserProfile> search(String nameContains, Role role, int page, int size);

    record PageSlice<T>(List<T> content, long totalElements) {
    }

    // Profiles that exist among these ids, in no particular order.
    List<UserProfile> findAllById(Collection<String> userIds);

    // Other BUYER or SELLER profiles with the same phone (digits only, +84 as 0) or tax code, oldest first (#911).
    List<UserProfile> findSharingPhoneOrTaxCode(UserProfile profile, int limit);

    // Insert only: a duplicate userId raises UserAlreadyExistsException.
    UserProfile save(UserProfile userProfile);

    // Existing profile only: never inserts. Must run in the transaction that loaded the profile;
    // if another transaction changed it since that load, throws ConcurrentProfileUpdateException.
    UserProfile update(UserProfile userProfile);

    Optional<UserProfile> findById(UserId userId);

    // Locks the profile row until the caller's transaction ends (SELECT ... FOR UPDATE). The row exists for every
    // registered user, so this serializes per user even when no other row to lock exists yet. Must run inside a
    // transaction.
    Optional<UserProfile> findByIdForUpdate(UserId userId);

    boolean existsById(UserId userId);

    // Increments the profile's optimistic-lock version without changing it, so a transaction that loaded the profile
    // before this one commits fails its update with ConcurrentProfileUpdateException. Removing a KYC document does
    // this: a verify that read the documents before the removal must not succeed (#748). Caller's transaction.
    void bumpVersion(UserId userId);

    // Removes the profile row. Caller's transaction; an absent row does nothing.
    void deleteById(UserId userId);

    // The BUYER or SELLER that proved this phone or address (account recovery, design §14). Ids only, so a locked read
    // after it is fresh.
    Optional<String> findTraderIdByVerifiedPhone(String phone);

    Optional<String> findTraderIdByVerifiedEmail(String email);

    // True when a user other than userId has already verified this phone (D141: one account per phone).
    boolean isPhoneVerifiedByAnotherUser(String phone, UserId userId);

    // True when a user other than userId has already proven this address (case-insensitive).
    boolean isEmailVerifiedByAnotherUser(String email, UserId userId);

    // The KYC queue in submission order (registration or last resubmission), oldest first unless newestFirst. page is
    // zero-based. Only profiles whose email is verified (UserProfile.isEmailVerified()) are listed and counted (D45).
    List<UserProfile> findKycQueue(VerificationStatus status, KycQueueFilter filter, boolean newestFirst, int page,
                                   int size);

    // How many profiles match the filter in each status; every status is present.
    Map<VerificationStatus, Long> countKycQueue(KycQueueFilter filter);

    // nameContains: part of organizationName, null for no name filter; role: null for every role.
    record KycQueueFilter(String nameContains, Role role) {
    }

    // Lock projection (design §2.2). Both apply only when lockRevision is greater than the stored revision, checked
    // and written in one statement, and return false otherwise (older revision or unknown user). Caller's transaction.

    // lockedUntil becomes the incoming value: reputation-service sends the effective lock over all active locks (D53),
    // so the newest revision is authoritative and an older, longer value must not survive an out-of-order delivery.
    boolean applyLock(UserId userId, Instant lockedUntil, long lockRevision);

    // lockedUntil becomes effectiveLockedUntil as computed by reputation-service; null means no active lock.
    boolean applyUnlock(UserId userId, Instant effectiveLockedUntil, long lockRevision);
}
